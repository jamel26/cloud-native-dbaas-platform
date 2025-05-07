package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clouddbplatform.Repositories.UsageRecordRepository;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.UsageRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Service
public class UsageRecordService {

    private static final Logger logger = LoggerFactory.getLogger(UsageRecordService.class);

    @Autowired
    private DBinstanceService dbInstanceService;

    @Autowired
    private UsageRecordRepository usageRecordRepository;

    @Autowired
    private RestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${prometheus.url}")
    private String prometheusUrl;

    @Scheduled(fixedRate = 300000) // Every 5 minutes
    public void collectMetrics() {
        List<DBinstance> instances = dbInstanceService.getAllInstances();

        for (DBinstance instance : instances) {
            try {
                double cpuUsage = queryPrometheus("sum(rate(container_cpu_usage_seconds_total{pod=~\"" + instance.getName() + ".*\", namespace=\"default\"}[5m]))");
                double ramUsage = queryPrometheus("sum(container_memory_working_set_bytes{pod=~\"" + instance.getName() + ".*\", namespace=\"default\"})");
                double storageUsed = queryPrometheus("kubelet_volume_stats_used_bytes{persistentvolumeclaim=\"" + instance.getName() + "-pvc\", namespace=\"default\"}");
                double storageUsage = (storageUsed / (instance.getStorageSize() * 1_073_741_824.0)) * 100; // Convert GiB to bytes
                UsageRecord record = new UsageRecord();
                record.setDatabase(instance);

                // CPU Usage
                record.setCpuUsage(getCpuUsage(instance));

                // RAM Usage
                record.setRamUsage(getRamUsage(instance));

                // Storage Usage
                record.setStorageUsed(getStorageUsed(instance));

                usageRecordRepository.save(record);
                logger.info("Metrics collected for instance: {}", instance.getName());

            } catch (Exception e) {
                System.err.println("Failed to collect metrics for instance " + instance.getName() + ": " + e.getMessage());
            }
        }
    }

    public List<UsageRecord> getRecordsByInstanceName(String instanceName) {
        return usageRecordRepository.findByDatabase_Name(instanceName);
    }

    private double getCpuUsage(DBinstance instance) {
        String query = String.format(
                "sum(rate(container_cpu_usage_seconds_total{pod=~\"%s.*\", namespace=\"default\"}[5m]))",
                instance.getName()
        );
        return queryPrometheus(query);
    }

    private long getRamUsage(DBinstance instance) {
        String query = String.format(
                "sum(container_memory_working_set_bytes{pod=~\"%s.*\", namespace=\"default\"})",
                instance.getName()
        );
        return (long) queryPrometheus(query);
    }

    private long getStorageUsed(DBinstance instance) {
        String query = String.format(
                "kubelet_volume_stats_used_bytes{persistentvolumeclaim=\"%s-pvc\", namespace=\"default\"}",
                instance.getName()
        );
        return (long) queryPrometheus(query);
    }

    private double queryPrometheus(String query) {
        try {
            String url = prometheusUrl + "/api/v1/query?query=" + URLEncoder.encode(query, StandardCharsets.UTF_8);
            String response = restTemplate.getForObject(url, String.class);
            System.out.println("Prometheus query: " + query + ", response: " + response);
            // Parse response (simplified, adjust based on actual Prometheus response format)
            Map<String, Object> result = new ObjectMapper().readValue(response, Map.class);
            List<Map<String, Object>> results = (List<Map<String, Object>>) ((Map<String, Object>) result.get("data")).get("result");
            if (!results.isEmpty()) {
                String value = (String) results.get(0).get("value").toString();
                return Double.parseDouble(value.split(",")[1].replaceAll("[^0-9.]", ""));
            }
            return 0.0;
        } catch (Exception e) {
            System.err.println("Error querying Prometheus for '" + query + "': " + e.getMessage());
            return 0.0;
        }
    }

    public List<UsageRecord> getAllUsageRecords() {
        return usageRecordRepository.findAll();
    }
}
