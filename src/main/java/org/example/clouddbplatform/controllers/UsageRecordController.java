package org.example.clouddbplatform.controllers;

import org.example.clouddbplatform.dto.UsageSummaryDTO;
import org.example.clouddbplatform.entites.UsageRecord;
import org.example.clouddbplatform.services.UsageRecordService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/api/usage-records")
@CrossOrigin(origins = "*")
public class UsageRecordController {

    @Autowired
    private UsageRecordService usageRecordService;

    // ✅ Get all usage records
    @GetMapping
    public ResponseEntity<List<UsageRecord>> getAllUsageRecords() {
        List<UsageRecord> records = usageRecordService.getAllUsageRecords();
        return ResponseEntity.ok(records);
    }

    // ✅ Get records by DB instance name
    @GetMapping("/instance/{name}")
    public ResponseEntity<List<UsageRecord>> getRecordsByInstanceName(@PathVariable String name) {
        List<UsageRecord> records = usageRecordService.getRecordsByInstanceName(name);
        if (records.isEmpty()) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(records);
    }

    // 🆕 Optional: Get usage by instance name and time range (useful for billing)
    @GetMapping("/instance/{name}/range")
    public ResponseEntity<List<UsageRecord>> getUsageByDateRange(
            @PathVariable String name,
            @RequestParam("start") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam("end") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end
    ) {
        List<UsageRecord> records = usageRecordService.getRecordsByInstanceNameAndRange(name, start, end);
        return records.isEmpty() ? ResponseEntity.noContent().build() : ResponseEntity.ok(records);
    }

    @GetMapping("/summary/{name}")
    public ResponseEntity<UsageSummaryDTO> getSummary(
            @PathVariable String name,
            @RequestParam("start") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam("end") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end) {
        return ResponseEntity.ok(usageRecordService.getAggregatedUsage(name, start, end));
    }

    @GetMapping(value = "/export", produces = "text/csv")
    public ResponseEntity<String> exportCsv(
            @RequestParam("name") String name,
            @RequestParam("start") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime start,
            @RequestParam("end") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) LocalDateTime end) {

        List<UsageRecord> records = usageRecordService.getRecordsByInstanceNameAndRange(name, start, end);
        StringBuilder csv = new StringBuilder("timestamp,cpuUsage,ramUsage,storageUsed,storageUsage\n");
        for (UsageRecord record : records) {
            csv.append(record.getTimestamp()).append(",")
                    .append(record.getCpuUsage()).append(",")
                    .append(record.getRamUsage()).append(",")
                    .append(record.getStorageUsed()).append(",")
                    .append(record.getStorageUsage()).append("\n");
        }

        return ResponseEntity.ok(csv.toString());
    }
}
