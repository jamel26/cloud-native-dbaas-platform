package org.example.clouddbplatform.controllers;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.entites.Invoice;
import org.example.clouddbplatform.services.InvoiceService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/api/invoices")
@RequiredArgsConstructor
public class InvoiceController {
    private final InvoiceService invoiceService;

    @GetMapping("/user/{userId}")
    public List<Invoice> getInvoicesByUser(@PathVariable Long userId) {
        return invoiceService.getInvoicesByUser(userId);
    }

    @GetMapping("/{id}")
    public Invoice getInvoiceById(@PathVariable Long id) {
        return invoiceService.getInvoiceById(id);
    }

    @GetMapping("/{id}/pdf")
    public ResponseEntity<byte[]> downloadInvoicePdf(@PathVariable Long id) {
        byte[] pdfBytes = invoiceService.generateInvoicePdf(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=invoice_" + id + ".pdf")
                .contentType(MediaType.APPLICATION_PDF)
                .body(pdfBytes);
    }
//
//    @PostMapping("/{id}/send-email")
//    public ResponseEntity<Void> sendInvoiceEmail(@PathVariable Long id) {
//        invoiceService.sendInvoiceEmail(id);
//        return ResponseEntity.ok().build();
//    }
    @PostMapping("/{invoiceId}/mark-paid")
    public ResponseEntity<Void> markInvoicePaid(
            @PathVariable Long invoiceId,
            @RequestParam String provider,
            @RequestParam String ref
    ) {
        invoiceService.markInvoicePaid(invoiceId, provider, ref);
        return ResponseEntity.ok().build();
    }
}
