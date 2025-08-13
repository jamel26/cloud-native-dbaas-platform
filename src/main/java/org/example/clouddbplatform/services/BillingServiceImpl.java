package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.*;
import org.example.clouddbplatform.dto.EstimatedBillDTO;
import org.example.clouddbplatform.dto.UsageSummaryDTO;
import org.example.clouddbplatform.entites.*;
import org.example.clouddbplatform.events.DBinstanceDeletedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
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

    private static final int HOURS_IN_MONTH = 720;

    /** For TEST: run every 5 minutes (keep as you asked). */
    @Override
    @Scheduled(cron = "0 */5 * * * ?")
    @Transactional
    public void generateMonthlyInvoices() {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime startOfLastMonth = now.minusMonths(1).withDayOfMonth(1).withHour(0).withMinute(0).withSecond(0).withNano(0);
        LocalDateTime endOfLastMonth = startOfLastMonth.plusMonths(1).minusNanos(1);

        List<DBinstance> instances = dbInstanceService.getAllInstances();
        for (DBinstance instance : instances) {
            if (instance.getBillingMode() != null) {
                generateInvoice(instance, startOfLastMonth, endOfLastMonth);
            }
        }
    }

    @Override
    @Transactional
    public Invoice generateInvoice(DBinstance instance, LocalDateTime start, LocalDateTime end) {
        if (end.isBefore(start)) throw new IllegalArgumentException("End must be after start");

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

        double total = lines.stream().mapToDouble(InvoiceLine::getAmount).sum();

        Invoice invoice = new Invoice();
        invoice.setInstance(instance);
        invoice.setUser(instance.getOwner());
        invoice.setPeriodStart(start);
        invoice.setPeriodEnd(end);
        invoice.setTotal(total);
        invoice.setCurrency("TND");
        invoice.setStatus(InvoiceStatus.DUE);
        invoice.setCreatedAt(LocalDateTime.now());
        invoice.setDueDate(LocalDateTime.now().plusDays(7));
        invoice.setBillingModeSnapshot(instance.getBillingMode());

        if (instance.getBillingMode() == BillingMode.PACK) {
            ObjectNode planSnapshot = objectMapper.valueToTree(instance.getPlan());
            invoice.setPlanSnapshot(planSnapshot.toString());
        }

        invoice = invoiceRepository.save(invoice);
        for (InvoiceLine line : lines) {
            line.setInvoice(invoice);
            invoiceLineRepository.save(line);
        }

        instance.setLastInvoicedAt(end);
        repository.save(instance);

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

    @Override
    public List<InvoiceLine> computePaygCost(UsageSummaryDTO usage, PriceConfig pricing,
                                             LocalDateTime start, LocalDateTime end) {
        List<InvoiceLine> lines = new ArrayList<>();
        long hours = Math.max(1, ChronoUnit.HOURS.between(start, end));

        // CPU: avg cores * hours
        double cpuCoreHours = usage.getAvgCpuUsage() * hours;
        lines.add(new InvoiceLine(InvoiceLineType.CPU, cpuCoreHours, pricing.getCpuPricePerCoreHour()));

        // RAM: keep your current unit assumption (totalRamUsage presumably GB) * hours
        double ramGbHours = (usage.getTotalRamUsage() / 1024.0) * hours; // if totalRamUsage is MB avg, /1024 => GB
        lines.add(new InvoiceLine(InvoiceLineType.RAM, ramGbHours, pricing.getRamPricePerGbHour()));

        // Storage: prorate to GB-months
        double storageGbMonths = (usage.getTotalStorageUsed() / 1_073_741_824.0) * (hours / (double) HOURS_IN_MONTH);
        lines.add(new InvoiceLine(InvoiceLineType.STORAGE, storageGbMonths, pricing.getStoragePricePerGbMonth()));

        lines.forEach(line -> line.setAmount(line.getQuantity() * line.getUnitPrice()));
        return lines;
    }

    @Override
    public List<InvoiceLine> computePackCost(UsageSummaryDTO usage, Plan plan,
                                             LocalDateTime start, LocalDateTime end) {
        List<InvoiceLine> lines = new ArrayList<>();
        long hours = Math.max(1, ChronoUnit.HOURS.between(start, end));

        // Base monthly fee
        lines.add(new InvoiceLine(InvoiceLineType.PLAN_BASE, 1.0, plan.getMonthlyPrice()));

        // CPU overage (allowance = cores * hours)
        double cpuCoreHours = usage.getAvgCpuUsage() * hours;
        double cpuAllowance = plan.getIncludedCpuCores() * hours;
        double overCpu = cpuCoreHours - cpuAllowance;
        if (overCpu > 0) {
            lines.add(new InvoiceLine(InvoiceLineType.OVERAGE_CPU, overCpu, plan.getOverageCpuPricePerCoreHour()));
        }

        // RAM overage (plan is GB-hours/month -> prorate by hours)
        double ramGbHours = (usage.getTotalRamUsage() / 1024.0) * hours;
        double proratedRamAllowance = plan.getIncludedRamGbHours() * (hours / (double) HOURS_IN_MONTH);
        double overRam = ramGbHours - proratedRamAllowance;
        if (overRam > 0) {
            lines.add(new InvoiceLine(InvoiceLineType.OVERAGE_RAM, overRam, plan.getOverageRamPricePerGbHour()));
        }

        // Storage overage in GB-months (prorated)
        double storageGbMonths = (usage.getTotalStorageUsed() / 1_073_741_824.0) * (hours / (double) HOURS_IN_MONTH);
        double storageAllowanceGbMonths = plan.getIncludedStorageGb() * (hours / (double) HOURS_IN_MONTH);
        double overStorage = storageGbMonths - storageAllowanceGbMonths;
        if (overStorage > 0) {
            lines.add(new InvoiceLine(InvoiceLineType.OVERAGE_STORAGE, overStorage, plan.getOverageStoragePricePerGbMonth()));
        }

        lines.forEach(line -> line.setAmount(line.getQuantity() * line.getUnitPrice()));
        return lines;
    }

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

        double estimatedTotal = estimatedLines.stream().mapToDouble(InvoiceLine::getAmount).sum();

        return new EstimatedBillDTO(
                instance.getName(),
                instance.getIdDBinstance().longValue(),
                periodStart,
                periodEnd,
                estimatedTotal,
                "TND",
                estimatedLines.stream().map(l -> new EstimatedBillDTO.EstimatedBillLineDTO(
                        l.getType().name(), l.getQuantity(), l.getUnitPrice(), l.getAmount()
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
}
