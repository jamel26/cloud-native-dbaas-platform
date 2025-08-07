package org.example.clouddbplatform.services;

import org.example.clouddbplatform.entites.Payment;
import org.example.clouddbplatform.entites.PaymentStatus;

public interface PaymentService {
    Payment createPaymentIntent(Long invoiceId, String provider);

    void handleWebhook(String payload, String signature); // Webhook Stripe

    void updateInvoiceStatusFromPayment(Long invoiceId, PaymentStatus status, String providerRef);
}

