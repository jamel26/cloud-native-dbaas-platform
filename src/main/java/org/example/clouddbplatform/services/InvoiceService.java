package org.example.clouddbplatform.services;

import org.example.clouddbplatform.entites.Invoice;

import java.time.LocalDateTime;
import java.util.List;

public interface InvoiceService {
    Invoice getInvoiceById(Long id);
    List<Invoice> getInvoicesByUser(Long userId);
    List<Invoice> getInvoicesByInstance(Long instanceId);
    List<Invoice> getInvoicesByPeriod(LocalDateTime start, LocalDateTime end);

    byte[] generateInvoicePdf(Long invoiceId); // Export PDF

    //void sendInvoiceEmail(Long invoiceId); // Envoi mail
    void markInvoicePaid(Long invoiceId, String provider, String ref);

}
