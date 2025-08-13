package org.example.clouddbplatform.controllers;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.dto.EstimatedBillDTO;
import org.example.clouddbplatform.dto.PaymentRequest;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.Invoice;
import org.example.clouddbplatform.services.BillingService;
import org.example.clouddbplatform.services.DBinstanceService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;

@RestController
@RequestMapping("/api/billing")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")
public class BillingController {

    private final BillingService billingService;
    private final DBinstanceService dbInstanceService;

    @PostMapping("/generate-monthly-invoices")
    public ResponseEntity<String> triggerMonthlyInvoices() {
        try {
            billingService.generateMonthlyInvoices(); // cron also runs this (every 5min for test)
            return ResponseEntity.ok("Monthly invoices generation triggered successfully.");
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to trigger monthly invoices generation: " + e.getMessage());
        }
    }

    @PostMapping("/generate-invoice/{instanceId}")
    public ResponseEntity<?> generateInvoiceForInstance(@PathVariable Long instanceId,
                                                        @RequestParam String start,
                                                        @RequestParam String end,
                                                        Authentication authentication) {
        try {
            String email = authentication.getName();
            DBinstance instance = dbInstanceService.findUserInstanceById(instanceId, email)
                    .orElseThrow(() -> new IllegalArgumentException("Instance not found or not owned by user"));

            LocalDateTime periodStart = LocalDateTime.parse(start);
            LocalDateTime periodEnd = LocalDateTime.parse(end);

            Invoice invoice = billingService.generateInvoice(instance, periodStart, periodEnd);
            return ResponseEntity.status(HttpStatus.CREATED).body(invoice);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error generating invoice: " + e.getMessage());
        }
    }

    @PostMapping("/generate-prorated-on-deletion/{instanceId}")
    public ResponseEntity<?> generateProRatedInvoice(@PathVariable Long instanceId,
                                                     Authentication authentication) {
        try {
            String email = authentication.getName();
            dbInstanceService.findUserInstanceById(instanceId, email)
                    .orElseThrow(() -> new IllegalArgumentException("Instance not found or not owned by user"));

            Invoice invoice = billingService.generateProRatedInvoiceOnDeletion(instanceId);
            return ResponseEntity.status(HttpStatus.CREATED).body(invoice);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error generating pro-rated invoice: " + e.getMessage());
        }
    }

    @PutMapping("/mark-paid/{invoiceId}")
    public ResponseEntity<String> markInvoiceAsPaid(@PathVariable Long invoiceId,
                                                    @RequestBody PaymentRequest request) {
        try {
            billingService.markInvoicePaid(invoiceId, request.getPaymentProvider(), request.getProviderRef());
            return ResponseEntity.ok("Invoice " + invoiceId + " marked as paid successfully.");
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to mark invoice " + invoiceId + " as paid: " + e.getMessage());
        }
    }

    @GetMapping("/estimate-bill/{instanceId}")
    public ResponseEntity<?> getEstimatedBill(@PathVariable Long instanceId,
                                              Authentication authentication) {
        try {
            String email = authentication.getName();
            dbInstanceService.findUserInstanceById(instanceId, email)
                    .orElseThrow(() -> new IllegalArgumentException("Instance not found or not owned by user"));

            EstimatedBillDTO estimatedBill = billingService.estimateCurrentBill(instanceId);
            return ResponseEntity.ok(estimatedBill);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Failed to estimate bill: " + e.getMessage());
        }
    }
}
