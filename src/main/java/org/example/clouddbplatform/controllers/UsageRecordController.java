package org.example.clouddbplatform.controllers;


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
public class UsageRecordController {

    @Autowired
    private UsageRecordService usageRecordService;

    // Get all usage records
    @GetMapping
    public ResponseEntity<List<UsageRecord>> getAllUsageRecords() {
        List<UsageRecord> records = usageRecordService.getAllUsageRecords();
        return ResponseEntity.ok(records);
    }
    @GetMapping("/instance/{name}")
    public List<UsageRecord> getRecordsByInstanceName(@PathVariable String name) {
        return usageRecordService.getRecordsByInstanceName(name);
    }



}