package org.example.clouddbplatform.services;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.InvoiceRepository;
import org.example.clouddbplatform.entites.Invoice;
import org.example.clouddbplatform.entites.InvoiceStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class InvoiceServiceImpl implements  InvoiceService{
    private final InvoiceRepository invoiceRepository;
    //private final JavaMailSender mailSender; // for email
    private final PdfGeneratorService pdfGeneratorService; // you can create this bean to handle PDF export
    @Override
    public Invoice getInvoiceById(Long id) {
        return invoiceRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Invoice not found"));
    }

    @Override
    public List<Invoice> getInvoicesByUser(Long userId) {
        return invoiceRepository.findByUserId(userId);
    }

    @Override
    public List<Invoice> getInvoicesByInstance(Long instanceId) {
        // CORRECTED: Call the new repository method and change the parameter type.
        // The original method `findByInstanceId` no longer exists.
        return invoiceRepository.findByInstance_IdDBinstance(instanceId.intValue());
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
//
//    @Override
//    public void sendInvoiceEmail(Long invoiceId) {
//        Invoice invoice = getInvoiceById(invoiceId);
//        byte[] pdf = generateInvoicePdf(invoiceId);
//
//        // send using mailSender
//        // build MimeMessage, attach PDF
//    }
    @Override
    public void markInvoicePaid(Long invoiceId, String provider, String ref) {
        Invoice invoice = getInvoiceById(invoiceId);
        invoice.setStatus(InvoiceStatus.PAID);
        // Optionally: store payment provider info
        invoiceRepository.save(invoice);
    }
}
