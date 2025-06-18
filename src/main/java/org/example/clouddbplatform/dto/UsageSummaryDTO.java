package org.example.clouddbplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class UsageSummaryDTO {
    private String instanceName;
    private double avgCpuUsage;
    private long totalRamUsage;
    private long totalStorageUsed;
    private double avgStoragePercentage;

    public UsageSummaryDTO(String instanceName, double cpu, long ram, long storage, double total) {
        this.instanceName = instanceName;
        this.avgCpuUsage = cpu;
        this.totalRamUsage = ram;
        this.totalStorageUsed = storage;
        this.avgStoragePercentage = total;
    }

}
