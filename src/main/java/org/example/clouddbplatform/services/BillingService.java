package org.example.clouddbplatform.services;

import org.example.clouddbplatform.dto.EstimatedBillDTO;
import org.example.clouddbplatform.dto.UsageSummaryDTO;
import org.example.clouddbplatform.entites.*;

import java.time.LocalDateTime;
import java.util.List;

public interface BillingService {

    void generateMonthlyInvoices();


    Invoice generateInvoice(DBinstance instance, LocalDateTime start, LocalDateTime end);


    Invoice generateProRatedInvoiceOnDeletion(Long instanceId);


    List<InvoiceLine> computePaygCost(UsageSummaryDTO usage, PriceConfig pricing, LocalDateTime start, LocalDateTime end);


    List<InvoiceLine> computePackCost(UsageSummaryDTO usage, Plan plan, LocalDateTime start, LocalDateTime end);


    void markInvoicePaid(Long invoiceId, String paymentProvider, String providerRef);
    EstimatedBillDTO estimateCurrentBill(Long instanceId);

}
