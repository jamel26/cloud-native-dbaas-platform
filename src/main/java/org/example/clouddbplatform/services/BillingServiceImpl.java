// src/main/java/org/example/clouddbplatform/services/BillingServiceImpl.java
package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.*;
import org.example.clouddbplatform.dto.EstimatedBillDTO;
import org.example.clouddbplatform.dto.UsageSummaryDTO;
import org.example.clouddbplatform.entites.*;
import org.example.clouddbplatform.events.DBinstanceDeletedEvent;
import org.example.clouddbplatform.events.InvoiceCreatedEvent;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class BillingServiceImpl implements BillingService {

    private final DBinstanceService dbInstanceService;
    private final UsageRecordService usageRecordService;
    private final InvoiceRepository invoiceRepository;
    private final InvoiceLineRepository invoiceLineRepository;
    private final PriceConfigRepository priceConfigRepository;
    private final ObjectMapper objectMapper;
    private final DatabaseInstanceRepository repository;
    private final ApplicationEventPublisher eventPublisher;

    /** Rounding/scale policy */
    private static final RoundingMode RM = RoundingMode.HALF_UP;
    private static final int MONEY_SCALE = 2;   // currency: 2 dp
    private static final int QTY_SCALE   = 3;   // quantities: 3 dp
    private static final BigDecimal GB_BYTES = BigDecimal.valueOf(1_073_741_824L);

    // ---------- scheduler ----------

    /** For TEST: run every 5 minutes. In prod, run monthly. */
    @Override
    @Scheduled(cron = "0 */30 * * * *", zone = "${billing.tz:UTC}") // every 30 minutes
    @Transactional
    public void generateMonthlyInvoices() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startOfLastMonth = now.minusMonths(1)
                .withDayOfMonth(1).withHour(0).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime endOfLastMonth = startOfLastMonth.plusMonths(1).minusNanos(1);

        List<DBinstance> instances = dbInstanceService.getAllInstances();
        for (DBinstance instance : instances) {
            if (instance.getBillingMode() != null) {
                generateInvoice(instance, startOfLastMonth, endOfLastMonth);
            }
        }
    }

    // ---------- public API ----------

    @Override
    @Transactional
    public Invoice generateInvoice(DBinstance instance, LocalDateTime start, LocalDateTime end) {
        if (end.isBefore(start)) throw new IllegalArgumentException("End must be after start");
        if (instance.getOwner() == null) throw new IllegalStateException("Invoice requires an owner user.");

        UsageSummaryDTO usage = usageRecordService.getAggregatedUsage(instance.getName(), start, end);
        List<InvoiceLine> lines;

        if (instance.getBillingMode() == BillingMode.PAYG) {
            PriceConfig pricing = priceConfigRepository.getActive();
            if (pricing == null) {
                throw new IllegalStateException("No active PriceConfig found. Please configure an active pricing plan.");
            }
            lines = computePaygCost(usage, pricing, start, end);
        } else if (instance.getBillingMode() == BillingMode.PACK && instance.getPlan() != null) {
            lines = computePackCost(usage, instance.getPlan(), start, end);
        } else {
            throw new IllegalStateException("Invalid billing mode or missing plan for instance: " + instance.getName());
        }

        BigDecimal total = lines.stream()
                .map(l -> BigDecimal.valueOf(l.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(MONEY_SCALE, RM);

        Invoice invoice = new Invoice();
        invoice.setInstance(instance);
        invoice.setUser(instance.getOwner());
        invoice.setPeriodStart(start);
        invoice.setPeriodEnd(end);
        invoice.setTotal(total.doubleValue());
        invoice.setCurrency("TND");
        invoice.setStatus(InvoiceStatus.DUE);
        invoice.setCreatedAt(LocalDateTime.now());
        invoice.setDueDate(LocalDateTime.now().plusDays(7));
        invoice.setBillingModeSnapshot(instance.getBillingMode());

        if (instance.getBillingMode() == BillingMode.PACK) {
            ObjectNode planSnapshot = objectMapper.valueToTree(instance.getPlan());
            invoice.setPlanSnapshot(planSnapshot.toString());
        }

        // Save once to obtain ID, then generate a readable invoice number and update
        invoice = invoiceRepository.save(invoice);
        String invNumber = String.format("INV-%s-%06d",
                YearMonth.from(LocalDateTime.now()).toString(), invoice.getId());
        invoice.setNumber(invNumber);
        invoice = invoiceRepository.save(invoice);

        // Persist lines
        for (InvoiceLine line : lines) {
            line.setInvoice(invoice);
            // ensure amount persisted matches rounding rules
            line.setAmount(roundMoney(line.getAmount()));
            invoiceLineRepository.save(line);
        }

        // update instance last invoiced marker
        instance.setLastInvoicedAt(end);
        repository.save(instance);

        // notify AFTER persist; listener will run AFTER COMMIT
        eventPublisher.publishEvent(new InvoiceCreatedEvent(invoice.getId()));

        return invoice;
    }

    @Override
    @Transactional
    public Invoice generateProRatedInvoiceOnDeletion(Long instanceId) {
        DBinstance instance = dbInstanceService.getInstanceById(instanceId)
                .orElseThrow(() -> new IllegalArgumentException("Instance not found with ID: " + instanceId));

        LocalDateTime lastBilled = (instance.getLastInvoicedAt() != null) ? instance.getLastInvoicedAt() : instance.getCreatedAt();
        LocalDateTime now = LocalDateTime.now();
        return generateInvoice(instance, lastBilled, now);
    }

    // ---------- pricing math ----------

    @Override
    public List<InvoiceLine> computePaygCost(UsageSummaryDTO usage, PriceConfig pricing,
                                             LocalDateTime start, LocalDateTime end) {
        List<InvoiceLine> lines = new ArrayList<>();

        BigDecimal hours = hoursBetween(start, end);                 // precise hours (e.g., 13.25h)
        BigDecimal monthHours = hoursInCalendarMonth(start);         // calendar-aware (e.g., 744)

        // CPU: avg cores * hours
        BigDecimal cpuCoreHours = bd(usage.getAvgCpuUsage()).multiply(hours);
        lines.add(line(InvoiceLineType.CPU, cpuCoreHours, bd(pricing.getCpuPricePerCoreHour())));

        // RAM: totalRamUsage MB(avg) -> GB, then GB-hours
        BigDecimal ramGb = bd(usage.getTotalRamUsage()).divide(BigDecimal.valueOf(1024.0), QTY_SCALE + 2, RM);
        BigDecimal ramGbHours = ramGb.multiply(hours);
        lines.add(line(InvoiceLineType.RAM, ramGbHours, bd(pricing.getRamPricePerGbHour())));

        // Storage: totalStorageUsed bytes(avg) -> GB-months (GB * hours / monthHours)
        BigDecimal storageGb = bd(usage.getTotalStorageUsed()).divide(GB_BYTES, QTY_SCALE + 2, RM);
        BigDecimal storageGbMonths = storageGb.multiply(hours).divide(monthHours, QTY_SCALE + 2, RM);
        lines.add(line(InvoiceLineType.STORAGE, storageGbMonths, bd(pricing.getStoragePricePerGbMonth())));

        return lines;
    }

    @Override
    public List<InvoiceLine> computePackCost(UsageSummaryDTO usage, Plan plan,
                                             LocalDateTime start, LocalDateTime end) {
        List<InvoiceLine> lines = new ArrayList<>();

        BigDecimal hours       = hoursBetween(start, end);
        BigDecimal monthHours  = hoursInCalendarMonth(start);
        BigDecimal periodFactor = hours.divide(monthHours, QTY_SCALE + 2, RM)   // fraction of month
                .min(BigDecimal.ONE).max(BigDecimal.ZERO);

        // Base monthly fee (prorated to partial months)
        BigDecimal baseQty = periodFactor;
        lines.add(line(InvoiceLineType.PLAN_BASE, baseQty, bd(plan.getMonthlyPrice())));

        // CPU overage (allowance = included cores * hours)
        BigDecimal cpuCoreHours = bd(usage.getAvgCpuUsage()).multiply(hours);
        BigDecimal cpuAllowance = bd(plan.getIncludedCpuCores()).multiply(hours);
        BigDecimal overCpu = cpuCoreHours.subtract(cpuAllowance).max(BigDecimal.ZERO);
        if (overCpu.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(line(InvoiceLineType.OVERAGE_CPU, overCpu, bd(plan.getOverageCpuPricePerCoreHour())));
        }

        // RAM overage (plan includes GB-hours per FULL month -> prorate by periodFactor)
        BigDecimal ramGb = bd(usage.getTotalRamUsage()).divide(BigDecimal.valueOf(1024.0), QTY_SCALE + 2, RM);
        BigDecimal ramGbHours = ramGb.multiply(hours);
        BigDecimal ramAllowance = bd(plan.getIncludedRamGbHours()).multiply(periodFactor);
        BigDecimal overRam = ramGbHours.subtract(ramAllowance).max(BigDecimal.ZERO);
        if (overRam.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(line(InvoiceLineType.OVERAGE_RAM, overRam, bd(plan.getOverageRamPricePerGbHour())));
        }

        // Storage overage in GB-months (prorated allowance)
        BigDecimal storageGb = bd(usage.getTotalStorageUsed()).divide(GB_BYTES, QTY_SCALE + 2, RM);
        BigDecimal storageGbMonths = storageGb.multiply(hours).divide(monthHours, QTY_SCALE + 2, RM);
        BigDecimal storageAllowanceGbMonths = bd(plan.getIncludedStorageGb()).multiply(periodFactor);
        BigDecimal overStorage = storageGbMonths.subtract(storageAllowanceGbMonths).max(BigDecimal.ZERO);
        if (overStorage.compareTo(BigDecimal.ZERO) > 0) {
            lines.add(line(InvoiceLineType.OVERAGE_STORAGE, overStorage, bd(plan.getOverageStoragePricePerGbMonth())));
        }

        return lines;
    }

    // ---------- payments / estimates ----------

    @Override
    @Transactional
    public void markInvoicePaid(Long invoiceId, String paymentProvider, String providerRef) {
        Invoice invoice = invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new IllegalArgumentException("Invoice not found"));
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaidAt(LocalDateTime.now());
        invoice.setPaymentProvider(paymentProvider);
        invoice.setPaymentReference(providerRef);
        invoiceRepository.save(invoice);
    }

    @Override
    public EstimatedBillDTO estimateCurrentBill(Long instanceId) {
        DBinstance instance = dbInstanceService.getInstanceById(instanceId)
                .orElseThrow(() -> new IllegalArgumentException("Instance not found with ID: " + instanceId));

        LocalDateTime periodStart = (instance.getLastInvoicedAt() != null) ? instance.getLastInvoicedAt() : instance.getCreatedAt();
        LocalDateTime periodEnd = LocalDateTime.now();

        if (periodStart.isAfter(periodEnd)) {
            return new EstimatedBillDTO(instance.getName(), instance.getIdDBinstance().longValue(),
                    periodStart, periodEnd, 0.0, "TND", new ArrayList<>());
        }

        UsageSummaryDTO usage = usageRecordService.getAggregatedUsage(instance.getName(), periodStart, periodEnd);
        List<InvoiceLine> estimatedLines;

        if (instance.getBillingMode() == BillingMode.PAYG) {
            PriceConfig pricing = priceConfigRepository.getActive();
            if (pricing == null) throw new IllegalStateException("No active PriceConfig found. Cannot estimate bill.");
            estimatedLines = computePaygCost(usage, pricing, periodStart, periodEnd);
        } else if (instance.getBillingMode() == BillingMode.PACK && instance.getPlan() != null) {
            estimatedLines = computePackCost(usage, instance.getPlan(), periodStart, periodEnd);
        } else {
            throw new IllegalStateException("Invalid billing mode or missing plan for instance: " + instance.getName());
        }

        BigDecimal estimatedTotal = estimatedLines.stream()
                .map(l -> BigDecimal.valueOf(l.getAmount()))
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(MONEY_SCALE, RM);

        return new EstimatedBillDTO(
                instance.getName(),
                instance.getIdDBinstance().longValue(),
                periodStart,
                periodEnd,
                estimatedTotal.doubleValue(),
                "TND",
                estimatedLines.stream().map(l -> new EstimatedBillDTO.EstimatedBillLineDTO(
                        l.getType().name(),
                        roundQty(l.getQuantity()),
                        roundUnit(l.getUnitPrice()),
                        roundMoney(l.getAmount())
                )).collect(Collectors.toList())
        );
    }

    /** Auto-generate prorated invoice when an instance is deleted. */
    @EventListener
    @Transactional
    public void onInstanceDeleted(DBinstanceDeletedEvent event) {
        try {
            generateProRatedInvoiceOnDeletion(event.getInstanceId());
        } catch (Exception ignored) { }
    }

    // ---------- helpers ----------

    private static BigDecimal bd(double v) {
        return BigDecimal.valueOf(v);
    }

    private static BigDecimal hoursBetween(LocalDateTime start, LocalDateTime end) {
        return bd(Duration.between(start, end).toMinutes())
                .divide(BigDecimal.valueOf(60), QTY_SCALE + 2, RM)
                .max(BigDecimal.ZERO);
    }

    private static BigDecimal hoursInCalendarMonth(LocalDateTime ref) {
        int days = ref.toLocalDate().lengthOfMonth();
        return BigDecimal.valueOf(days * 24L);
    }

    private InvoiceLine line(InvoiceLineType type, BigDecimal qty, BigDecimal unitPrice) {
        BigDecimal quantity = qty.max(BigDecimal.ZERO).setScale(QTY_SCALE, RM);
        BigDecimal unit     = unitPrice.max(BigDecimal.ZERO).setScale(4, RM); // more granular unit pricing
        BigDecimal amount   = unit.multiply(quantity).setScale(MONEY_SCALE, RM);

        InvoiceLine l = new InvoiceLine(type, quantity.doubleValue(), unit.doubleValue());
        l.setAmount(amount.doubleValue());
        return l;
    }

    private static double roundMoney(double v) {
        return BigDecimal.valueOf(v).setScale(MONEY_SCALE, RM).doubleValue();
    }

    private static double roundQty(double v) {
        return BigDecimal.valueOf(v).setScale(QTY_SCALE, RM).doubleValue();
    }

    private static double roundUnit(double v) {
        return BigDecimal.valueOf(v).setScale(4, RM).doubleValue();
    }
}
