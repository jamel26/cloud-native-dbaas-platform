// src/main/java/org/example/clouddbplatform/services/InvoiceServiceImpl.java
package org.example.clouddbplatform.services;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.InvoiceRepository;
import org.example.clouddbplatform.dto.InvoiceDTO;
import org.example.clouddbplatform.dto.InvoiceSimpleDTO;
import org.example.clouddbplatform.entites.Invoice;
import org.example.clouddbplatform.mappers.InvoiceMapper;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class InvoiceServiceImpl implements InvoiceService {

    private final InvoiceRepository invoiceRepository;
    private final PdfGeneratorService pdfGeneratorService;

    @Override
    public Invoice getInvoiceById(Long id) {
        return invoiceRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Invoice not found"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvoiceSimpleDTO> getInvoicesDTOByUser(Long userId) {
        // must fetch user + instance to avoid lazy problems in mapper
        return invoiceRepository.findAllForUserWithJoins(userId)
                .stream()
                .map(InvoiceMapper::toSimple)
                .toList();
    }

    @Override
    @Transactional(readOnly = true)
    public List<InvoiceDTO> getInvoicesByUserDetailed(Long userId) {
        // same fetch join; detailed mapping
        return invoiceRepository.findAllForUserWithJoins(userId)
                .stream()
                .map(InvoiceMapper::toDto)
                .toList();
    }

    @Override
    public List<Invoice> getInvoicesByInstance(Long instanceId) {
        return invoiceRepository.findByInstance_IdDBinstance(instanceId);
    }

    @Override
    public List<Invoice> getInvoicesByPeriod(LocalDateTime start, LocalDateTime end) {
        return invoiceRepository.findByPeriodStartBetween(start, end);
    }

    @Override
    public byte[] generateInvoicePdf(Long invoiceId) {
        Invoice invoice = getInvoiceById(invoiceId);
        return pdfGeneratorService.generatePdfForInvoice(invoice);
    }

    @Override
    public void markInvoicePaid(Long invoiceId, String provider, String ref) {
        // Intentionally left for BillingService in your design. Keep or implement here.
        throw new UnsupportedOperationException("Use BillingService.markInvoicePaid instead.");
    }
}
