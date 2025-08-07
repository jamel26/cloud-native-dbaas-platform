package org.example.clouddbplatform.dto;

@lombok.Data // Lombok to generate getters, setters, equals, hashCode, toString
@lombok.NoArgsConstructor
@lombok.AllArgsConstructor
public class PaymentRequest {
    private String paymentProvider;
    private String providerRef;

    public String getPaymentProvider() {
        return paymentProvider;
    }

    public void setPaymentProvider(String paymentProvider) {
        this.paymentProvider = paymentProvider;
    }

    public String getProviderRef() {
        return providerRef;
    }

    public void setProviderRef(String providerRef) {
        this.providerRef = providerRef;
    }
}
