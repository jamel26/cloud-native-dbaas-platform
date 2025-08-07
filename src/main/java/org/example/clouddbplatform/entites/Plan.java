package org.example.clouddbplatform.entites;

import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AllArgsConstructor;
import lombok.NoArgsConstructor;


@NoArgsConstructor
@Entity
@AllArgsConstructor
public class Plan {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String name;

    private double monthlyPrice;

    private double includedCpuCores;
    private double includedRamGbHours;
    private double includedStorageGb;

    private double overageCpuPricePerCoreHour;
    private double overageRamPricePerGbHour;
    private double overageStoragePricePerGbMonth;

    private boolean active = true;
    private String description;
    private String currency = "TND";

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public double getMonthlyPrice() {
        return monthlyPrice;
    }

    public void setMonthlyPrice(double monthlyPrice) {
        this.monthlyPrice = monthlyPrice;
    }

    public double getIncludedCpuCores() {
        return includedCpuCores;
    }

    public void setIncludedCpuCores(double includedCpuCores) {
        this.includedCpuCores = includedCpuCores;
    }

    public double getIncludedRamGbHours() {
        return includedRamGbHours;
    }

    public void setIncludedRamGbHours(double includedRamGbHours) {
        this.includedRamGbHours = includedRamGbHours;
    }

    public double getIncludedStorageGb() {
        return includedStorageGb;
    }

    public void setIncludedStorageGb(double includedStorageGb) {
        this.includedStorageGb = includedStorageGb;
    }

    public double getOverageCpuPricePerCoreHour() {
        return overageCpuPricePerCoreHour;
    }

    public void setOverageCpuPricePerCoreHour(double overageCpuPricePerCoreHour) {
        this.overageCpuPricePerCoreHour = overageCpuPricePerCoreHour;
    }

    public double getOverageRamPricePerGbHour() {
        return overageRamPricePerGbHour;
    }

    public void setOverageRamPricePerGbHour(double overageRamPricePerGbHour) {
        this.overageRamPricePerGbHour = overageRamPricePerGbHour;
    }

    public double getOverageStoragePricePerGbMonth() {
        return overageStoragePricePerGbMonth;
    }

    public void setOverageStoragePricePerGbMonth(double overageStoragePricePerGbMonth) {
        this.overageStoragePricePerGbMonth = overageStoragePricePerGbMonth;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getCurrency() {
        return currency;
    }

    public void setCurrency(String currency) {
        this.currency = currency;
    }
}
