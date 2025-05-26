package org.example.clouddbplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class UsageSummaryDTO {
    private String instanceName;
    private double avgCpuUsage;
    private long totalRamUsage;
    private long totalStorageUsed;
    private double avgStoragePercentage;
}
