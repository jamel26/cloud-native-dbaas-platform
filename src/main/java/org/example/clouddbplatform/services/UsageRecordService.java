package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clouddbplatform.Repositories.UsageRecordRepository;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.UsageRecord;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
@Service
public class UsageRecordService {

    @Autowired
    DBinstanceService dbInstanceService;
    @Autowired
    UsageRecordRepository usageRecordRepository;

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Scheduled(fixedRate = 300000) // Every 5 minutes
    public void collectMetrics() {
        List<DBinstance> instances = dbInstanceService.getAllInstances();
        for (DBinstance instance : instances) {
            UsageRecord record = new UsageRecord();
            record.setDatabase(instance);
            record.setCpuUsage(fetchCpuUsage(instance));
            record.setRamUsage(fetchRamUsage(instance));
            record.setStorageUsage(fetchStorageUsage(instance));
            record.setStorageUsed(fetchStorageUsed(instance)); // Add this
            record.setTimestamp(LocalDateTime.now());



            // CPU Usage
            String cpuQuery = String.format("sum(rate(container_cpu_usage_seconds_total{pod=~\"%s.*\", namespace=\"default\"}[5m]))", instance.getName());
            record.setCpuUsage(queryPrometheus(cpuQuery));

            // RAM Usage
            String ramQuery = String.format("sum(container_memory_working_set_bytes{pod=~\"%s.*\", namespace=\"default\"})", instance.getName());
            record.setRamUsage(queryPrometheus(ramQuery).longValue());

            // Storage Usage
            String storageQuery = String.format("kubelet_volume_stats_used_bytes{persistentvolumeclaim=\"%s-pvc\", namespace=\"default\"}", instance.getName());
            record.setStorageUsage(queryPrometheus(storageQuery).longValue());

            usageRecordRepository.save(record);
        }
    }

    private Double queryPrometheus(String query) {
        try {
            String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.toString());
            String url = "http://192.168.204.153:30090/api/v1/query?query=" + encodedQuery;
            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode result = root.path("data").path("result");
            if (result.isArray() && result.size() > 0) {
                String value = result.get(0).path("value").get(1).asText();
                return Double.parseDouble(value);
            }
            return 0.0;
        } catch (Exception e) {
            return 0.0; // Log error in production
        }
    }
    // Add these methods to your existing UsageRecordService class

    public List<UsageRecord> getAllUsageRecords() {
        return usageRecordRepository.findAll();
    }


    private double fetchCpuUsage(DBinstance instance) {
        // TODO: Query Prometheus
        return 0.0; // Placeholder
    }

    private long fetchRamUsage(DBinstance instance) {
        // TODO: Query Prometheus
        return (long) 0.0; // Placeholder
    }

    private long fetchStorageUsage(DBinstance instance) {
        // TODO: Query Prometheus
        return (long) 0.0; // Placeholder
    }

    private double fetchStorageUsed(DBinstance instance) {
        // TODO: Query Prometheus for storage used
        return 10.0; // Dummy value for testing
    }


}
