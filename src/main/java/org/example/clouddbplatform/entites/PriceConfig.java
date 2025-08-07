package org.example.clouddbplatform.entites;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@NoArgsConstructor
@Entity
@AllArgsConstructor
public class PriceConfig {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private double cpuPricePerCoreHour;
    private double ramPricePerGbHour;
    private double storagePricePerGbMonth;
    private boolean active;

    private String currency = "TND";

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public double getCpuPricePerCoreHour() {
        return cpuPricePerCoreHour;
    }

    public void setCpuPricePerCoreHour(double cpuPricePerCoreHour) {
        this.cpuPricePerCoreHour = cpuPricePerCoreHour;
    }

    public double getRamPricePerGbHour() {
        return ramPricePerGbHour;
    }

    public void setRamPricePerGbHour(double ramPricePerGbHour) {
        this.ramPricePerGbHour = ramPricePerGbHour;
    }

    public double getStoragePricePerGbMonth() {
        return storagePricePerGbMonth;
    }

    public void setStoragePricePerGbMonth(double storagePricePerGbMonth) {
        this.storagePricePerGbMonth = storagePricePerGbMonth;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }
}
