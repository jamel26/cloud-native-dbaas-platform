package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.*;
import org.example.clouddbplatform.dto.EstimatedBillDTO;
import org.example.clouddbplatform.dto.UsageSummaryDTO;
import org.example.clouddbplatform.entites.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional; // Import Optional for null-safe operations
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
        UsageSummaryDTO usage = usageRecordService.getAggregatedUsage(instance.getName(), start, end);
        List<InvoiceLine> lines;

        if (instance.getBillingMode() == BillingMode.PAYG) {
            // --- FIX: Added a null-check for the PriceConfig object ---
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
    public List<InvoiceLine> computePaygCost(UsageSummaryDTO usage, PriceConfig pricing, LocalDateTime start, LocalDateTime end) {
        List<InvoiceLine> lines = new ArrayList<>();
        long periodHours = ChronoUnit.HOURS.between(start, end);
        if (periodHours <= 0) periodHours = 1;

        double cpuHours = usage.getAvgCpuUsage() * periodHours;
        lines.add(new InvoiceLine(InvoiceLineType.CPU, cpuHours, pricing.getCpuPricePerCoreHour()));

        double ramGbHours = (usage.getTotalRamUsage() / 1024.0) * periodHours;
        lines.add(new InvoiceLine(InvoiceLineType.RAM, ramGbHours, pricing.getRamPricePerGbHour()));

        double storageGb = usage.getTotalStorageUsed() / 1_073_741_824.0;
        lines.add(new InvoiceLine(InvoiceLineType.STORAGE, storageGb, pricing.getStoragePricePerGbMonth()));

        lines.forEach(line -> line.setAmount(line.getQuantity() * line.getUnitPrice()));
        return lines;
    }

    @Override
    public List<InvoiceLine> computePackCost(UsageSummaryDTO usage, Plan plan, LocalDateTime start, LocalDateTime end) {
        List<InvoiceLine> lines = new ArrayList<>();
        lines.add(new InvoiceLine(InvoiceLineType.PLAN_BASE, 1.0, plan.getMonthlyPrice()));
        long periodHours = ChronoUnit.HOURS.between(start, end);
        if (periodHours <= 0) periodHours = 1;

        double cpuHours = usage.getAvgCpuUsage() * periodHours;
        double overCpu = cpuHours - plan.getIncludedCpuCores();
        if (overCpu > 0) {
            lines.add(new InvoiceLine(InvoiceLineType.OVERAGE_CPU, overCpu, plan.getOverageCpuPricePerCoreHour()));
        }

        double ramGbHours = (usage.getTotalRamUsage() / 1024.0) * periodHours;
        double overRam = ramGbHours - plan.getIncludedRamGbHours();
        if (overRam > 0) {
            lines.add(new InvoiceLine(InvoiceLineType.OVERAGE_RAM, overRam, plan.getOverageRamPricePerGbHour()));
        }

        double storageGb = usage.getTotalStorageUsed() / 1_073_741_824.0;
        double overStorage = storageGb - plan.getIncludedStorageGb();
        if (overStorage > 0) {
            lines.add(new InvoiceLine(InvoiceLineType.OVERAGE_STORAGE, overStorage, plan.getOverageStoragePricePerGbMonth()));
        }

        lines.forEach(line -> line.setAmount(line.getQuantity() * line.getUnitPrice()));
        return lines;
    }

    @Override
    public void markInvoicePaid(Long invoiceId, String paymentProvider, String providerRef) {
        // TODO: Implement this method when payment integration is needed.
    }
    @Override
    public EstimatedBillDTO estimateCurrentBill(Long instanceId) {
        DBinstance instance = dbInstanceService.getInstanceById(instanceId)
                .orElseThrow(() -> new IllegalArgumentException("Instance not found with ID: " + instanceId));

        // Determine the period for estimation: ALWAYS start from instance creation time
        LocalDateTime periodStart = instance.getCreatedAt();
        LocalDateTime periodEnd = LocalDateTime.now();

        // Ensure the period is valid for calculation
        if (periodStart.isAfter(periodEnd)) {
            return new EstimatedBillDTO(
                    instance.getName(),
                    instance.getIdDBinstance().longValue(),
                    periodStart,
                    periodEnd,
                    0.0,
                    "TND",
                    new ArrayList<>()
            );
        }

        UsageSummaryDTO usage = usageRecordService.getAggregatedUsage(instance.getName(), periodStart, periodEnd);
        List<InvoiceLine> estimatedLines;

        if (instance.getBillingMode() == BillingMode.PAYG) {
            PriceConfig pricing = priceConfigRepository.getActive();
            if (pricing == null) {
                throw new IllegalStateException("No active PriceConfig found. Cannot estimate bill.");
            }
            estimatedLines = computePaygCost(usage, pricing, periodStart, periodEnd);
        } else if (instance.getBillingMode() == BillingMode.PACK && instance.getPlan() != null) {
            estimatedLines = computePackCost(usage, instance.getPlan(), periodStart, periodEnd);
        } else {
            throw new IllegalStateException("Invalid billing mode or missing plan for instance: " + instance.getName() + ". Cannot estimate bill.");
        }

        double estimatedTotal = estimatedLines.stream()
                .mapToDouble(InvoiceLine::getAmount)
                .sum();

        List<EstimatedBillDTO.EstimatedBillLineDTO> dtoLines = estimatedLines.stream()
                .map(line -> new EstimatedBillDTO.EstimatedBillLineDTO(
                        line.getType().name(),
                        line.getQuantity(),
                        line.getUnitPrice(),
                        line.getAmount()
                ))
                .collect(Collectors.toList());

        return new EstimatedBillDTO(
                instance.getName(),
                instance.getIdDBinstance().longValue(),
                periodStart,
                periodEnd,
                estimatedTotal,
                "TND",
                dtoLines
        );
    }
}
