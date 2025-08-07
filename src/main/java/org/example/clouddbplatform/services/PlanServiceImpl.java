package org.example.clouddbplatform.services;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.PlanRepository;
import org.example.clouddbplatform.entites.BillingMode;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.Plan;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class PlanServiceImpl implements PlanService {

    private final PlanRepository planRepository;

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

    @Override
    public Plan getCurrentPlanForInstance(DBinstance instance) {
        return null;
    }

    @Override
    public double resolveOverageCpuPrice(Plan plan) {
        return plan.getOverageCpuPricePerCoreHour(); // Supposé toujours avoir une valeur
    }

    @Override
    public double resolveOverageRamPrice(Plan plan) {
        return plan.getOverageRamPricePerGbHour();
    }

    @Override
    public double resolveOverageStoragePrice(Plan plan) {
        return plan.getOverageStoragePricePerGbMonth();
    }

}