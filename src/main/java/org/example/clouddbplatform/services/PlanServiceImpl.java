// src/main/java/org/example/clouddbplatform/services/PlanServiceImpl.java
package org.example.clouddbplatform.services;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.PlanRepository;
import org.example.clouddbplatform.entites.BillingMode;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.Plan;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.LocalDateTime;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

@Service
@RequiredArgsConstructor
public class PlanServiceImpl implements PlanService {

    private final PlanRepository planRepository;
    private final DBinstanceService dbinstanceService;   // used to provision/update TF resources
    private final BillingService billingService;         // used to create invoices

    // ---------- CRUD ----------

    @Override
    public Plan createPlan(Plan plan) {
        return planRepository.save(plan);
    }

    @Override
    public Plan updatePlan(Long id, Plan updated) {
        Plan existing = planRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Plan not found with ID: " + id));

        existing.setName(updated.getName());
        existing.setDescription(updated.getDescription());
        existing.setMonthlyPrice(updated.getMonthlyPrice());
        existing.setIncludedCpuCores(updated.getIncludedCpuCores());
        existing.setIncludedRamGbHours(updated.getIncludedRamGbHours());
        existing.setIncludedStorageGb(updated.getIncludedStorageGb());
        existing.setOverageCpuPricePerCoreHour(updated.getOverageCpuPricePerCoreHour());
        existing.setOverageRamPricePerGbHour(updated.getOverageRamPricePerGbHour());
        existing.setOverageStoragePricePerGbMonth(updated.getOverageStoragePricePerGbMonth());

        return planRepository.save(existing);
    }

    @Override
    public void deletePlan(Long id) {
        if (!planRepository.existsById(id)) {
            throw new IllegalArgumentException("Plan with ID " + id + " does not exist.");
        }
        planRepository.deleteById(id);
    }

    @Override
    public List<Plan> getAllPlans() {
        return planRepository.findAll();
    }

    @Override
    public Plan getPlanById(Long id) {
        return planRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Plan not found with ID: " + id));
    }

    // ---------- Helpers ----------

    @Override
    public Plan getCurrentPlanForInstance(DBinstance instance) {
        return instance.getPlan();
    }

    @Override
    public double resolveOverageCpuPrice(Plan plan) {
        return plan.getOverageCpuPricePerCoreHour();
    }

    @Override
    public double resolveOverageRamPrice(Plan plan) {
        return plan.getOverageRamPricePerGbHour();
    }

    @Override
    public double resolveOverageStoragePrice(Plan plan) {
        return plan.getOverageStoragePricePerGbMonth();
    }

    // ---------- Provision from plan (creates initial invoice) ----------

    @Override
    public DBinstance provisionInstanceFromPlan(Long planId, DBinstance seed) throws IOException {
        Plan plan = getPlanById(planId);
        if (seed == null) throw new IllegalArgumentException("Seed instance is required.");
        if (isBlank(seed.getName())) throw new IllegalArgumentException("DB name is required.");
        if (seed.getType() == null) throw new IllegalArgumentException("DB type is required.");
        if (isBlank(seed.getDbUsername())) throw new IllegalArgumentException("DB username is required.");
        if (isBlank(seed.getDbPassword())) throw new IllegalArgumentException("DB password is required.");
        if (seed.getOwner() == null) throw new IllegalArgumentException("Owner is required.");

        DBinstance inst = new DBinstance();

        // Required fields from seed
        inst.setName(seed.getName());
        inst.setType(seed.getType());
        inst.setDbUsername(seed.getDbUsername());
        inst.setDbPassword(seed.getDbPassword());
        inst.setOwner(seed.getOwner());

        // Optional passthroughs
        inst.setNamespace(seed.getNamespace());
        inst.setTags(seed.getTags());
        inst.setFirewallIps(seed.getFirewallIps());
        inst.setAvailabilityZone(seed.getAvailabilityZone());
        inst.setBackupEnabled(seed.isBackupEnabled());

        // Billing mode + plan
        inst.setPlan(plan);
        inst.setBillingMode(BillingMode.PACK);

        // Infra sizing derived from plan (seed values override when > 0)
        int replicas   = (seed.getReplicaCount() > 0) ? seed.getReplicaCount() : 1;
        int storageGi  = (seed.getStorageSize()  > 0) ? seed.getStorageSize()  : safeInt(plan.getIncludedStorageGb(), 10);
        int cpuCores   = safeInt(plan.getIncludedCpuCores(), 1);
        int derivedMax = Math.max(50, cpuCores * 100);
        int maxConn    = (seed.getMaxConnections() > 0) ? seed.getMaxConnections() : derivedMax;

        inst.setReplicaCount(replicas);
        inst.setStorageSize(storageGi);
        inst.setMaxConnections(maxConn);

        // Provision (this sets createdAt internally)
        DBinstance provisioned = dbinstanceService.provision(inst);

        // Create the initial invoice: from createdAt to end-of-month (fixed plan base, prorated)
        LocalDateTime start = provisioned.getCreatedAt();
        LocalDateTime end   = endOfMonth(start);
        billingService.generateInvoice(provisioned, start, end); // plan snapshot is handled inside BillingService

        return provisioned;
    }

    // ---------- Change plan (optional prorated close) ----------

    @Override
    @Transactional
    public DBinstance changeInstancePlan(Long instanceId, Long newPlanId, boolean chargeProratedNow) {
        DBinstance instance = dbinstanceService.getInstanceById(instanceId)
                .orElseThrow(() -> new IllegalArgumentException("Instance not found with ID: " + instanceId));
        Plan newPlan = getPlanById(newPlanId);

        if (chargeProratedNow) {
            LocalDateTime periodStart = (instance.getLastInvoicedAt() != null)
                    ? instance.getLastInvoicedAt()
                    : instance.getCreatedAt();
            LocalDateTime now = LocalDateTime.now();
            billingService.generateInvoice(instance, periodStart, now); // closes old plan period
            instance.setLastInvoicedAt(now);
        }

        instance.setPlan(newPlan);
        instance.setBillingMode(BillingMode.PACK);

        // If you want to enforce infra changes immediately, compute new sizes and call dbinstanceService.updateInstance(...)

        return dbinstanceService.getInstanceById(instance.getIdDBinstance().longValue()).orElse(instance);
    }

    // ---------- utils ----------

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }

    private static int safeInt(Number n, int def) {
        return (n == null) ? def : n.intValue();
    }

    private static LocalDateTime endOfMonth(LocalDateTime ref) {
        return ref.with(TemporalAdjusters.lastDayOfMonth()).withHour(23).withMinute(59).withSecond(59).withNano(999_000_000);
    }
}
