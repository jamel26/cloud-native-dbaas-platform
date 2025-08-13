// src/main/java/org/example/clouddbplatform/services/InvoiceService.java
package org.example.clouddbplatform.services;

import org.example.clouddbplatform.dto.InvoiceDTO;
import org.example.clouddbplatform.dto.InvoiceSimpleDTO;
import org.example.clouddbplatform.entites.Invoice;

import java.time.LocalDateTime;
import java.util.List;

public interface InvoiceService {

    Invoice getInvoiceById(Long id);

    /** SIMPLE list for Angular (has instanceId, userId, etc.). */
    List<InvoiceSimpleDTO> getInvoicesDTOByUser(Long userId);

    /** DETAILED list if you need names/lines elsewhere. */
    List<InvoiceDTO> getInvoicesByUserDetailed(Long userId);

    List<Invoice> getInvoicesByInstance(Long instanceId);

    List<Invoice> getInvoicesByPeriod(LocalDateTime start, LocalDateTime end);

    byte[] generateInvoicePdf(Long invoiceId);

    void markInvoicePaid(Long invoiceId, String provider, String ref);
}
