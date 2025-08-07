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
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.Optional;

@RestController
@RequestMapping("/api/billing")
@RequiredArgsConstructor
@CrossOrigin(origins = "*")

public class BillingController {
    private final BillingService billingService;
    private final DBinstanceService dbInstanceService; // Potentially needed to get DBinstance objects

    /**
     * Endpoint to manually trigger the monthly invoice generation process.
     * This is primarily for testing or manual administrative control, as it's typically scheduled.
     *
     * @return ResponseEntity indicating success or failure.
     */
    @PostMapping("/generate-monthly-invoices")
    public ResponseEntity<String> triggerMonthlyInvoices() {
        try {
            billingService.generateMonthlyInvoices();
            return ResponseEntity.ok("Monthly invoices generation triggered successfully.");
        } catch (Exception e) {
            // Log the exception details for debugging
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Failed to trigger monthly invoices generation: " + e.getMessage());
        }
    }

    /**
     * Endpoint to generate an invoice for a specific database instance for a given period.
     * This could be used for ad-hoc billing or re-billing.
     *
     * @param instanceId The ID of the database instance.
     * @param start The start date/time of the billing period (ISO-8601 format, e.g., "2024-01-01T00:00:00").
     * @param end The end date/time of the billing period (ISO-8601 format, e.g., "2024-01-31T23:59:59").
     * @return The generated Invoice.
     */
    @PostMapping("/generate-invoice/{instanceId}")
    public ResponseEntity<?> generateInvoiceForInstance(
            @PathVariable Long instanceId,
            @RequestParam String start,
            @RequestParam String end) {
        try {
            Optional<DBinstance> instanceOpt = dbInstanceService.getInstanceById(instanceId);
            if (instanceOpt.isEmpty()) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body("DB instance not found with ID: " + instanceId);
            }

            LocalDateTime periodStart = LocalDateTime.parse(start);
            LocalDateTime periodEnd = LocalDateTime.parse(end);

            Invoice invoice = billingService.generateInvoice(instanceOpt.get(), periodStart, periodEnd);
            return ResponseEntity.status(HttpStatus.CREATED).body(invoice);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
        } catch (IllegalStateException e) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage()); // For "Invalid billing mode" etc.
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error generating invoice: " + e.getMessage());
        }
    }

    /**
     * Endpoint to generate a pro-rated invoice when an instance is deleted.
     * This is typically called internally by the instance deletion logic, but exposed for demonstration/testing.
     *
     * @param instanceId The ID of the database instance that was deleted.
     * @return The generated pro-rated Invoice.
     */
    @PostMapping("/generate-prorated-on-deletion/{instanceId}")
    public ResponseEntity<?> generateProRatedInvoice(
            @PathVariable Long instanceId) {
        try {
            Invoice invoice = billingService.generateProRatedInvoiceOnDeletion(instanceId);
            return ResponseEntity.status(HttpStatus.CREATED).body(invoice);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body("Error generating pro-rated invoice: " + e.getMessage());
        }
    }

    /**
     * Endpoint to mark an invoice as paid.
     *
     * @param invoiceId The ID of the invoice to mark as paid.
     * @param request A DTO containing payment details (e.g., provider, reference).
     * @return ResponseEntity indicating success or failure.
     */
    @PutMapping("/mark-paid/{invoiceId}")
    public ResponseEntity<String> markInvoiceAsPaid(
            @PathVariable Long invoiceId,
            @RequestBody PaymentRequest request) { // Create a simple DTO for payment details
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
    public ResponseEntity<?> getEstimatedBill(@PathVariable Long instanceId) {
        try {
            EstimatedBillDTO estimatedBill = billingService.estimateCurrentBill(instanceId);
            return ResponseEntity.ok(estimatedBill);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(e.getMessage());
        } catch (IllegalStateException e) {
            return ResponseEntity.status(500).body(e.getMessage());
        } catch (Exception e) {
            return ResponseEntity.internalServerError().body("Failed to estimate bill: " + e.getMessage());
        }
    }



}
