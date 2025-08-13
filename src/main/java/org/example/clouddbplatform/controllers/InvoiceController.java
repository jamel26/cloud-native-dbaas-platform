// src/main/java/org/example/clouddbplatform/controllers/InvoiceController.java
package org.example.clouddbplatform.controllers;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.dto.InvoiceDTO;
import org.example.clouddbplatform.dto.InvoiceSimpleDTO;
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
@CrossOrigin(origins = "*")
public class InvoiceController {

    private final InvoiceService invoiceService;

    // Angular expects instanceId, so return the "simple" DTO here
    @GetMapping("/user/{userId}")
    public List<InvoiceSimpleDTO> getInvoicesByUser(@PathVariable Long userId) {
        return invoiceService.getInvoicesDTOByUser(userId);
    }

    // Optional: keep a detailed endpoint if you also need names/lines somewhere else
    @GetMapping("/user/{userId}/detailed")
    public List<InvoiceDTO> getInvoicesByUserDetailed(@PathVariable Long userId) {
        return invoiceService.getInvoicesByUserDetailed(userId);
    }

    // If your UI doesn’t use this, you can later switch it to a DTO too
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
}
