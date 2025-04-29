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
                logger.error("Failed to collect metrics for instance {}: {}", instance.getName(), e.getMessage());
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
            String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.toString());
            String url = prometheusUrl + "?query=" + encodedQuery;

            ResponseEntity<String> response = restTemplate.getForEntity(url, String.class);
            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode result = root.path("data").path("result");

            if (result.isArray() && result.size() > 0) {
                String value = result.get(0).path("value").get(1).asText();
                return Double.parseDouble(value);
            }
            return 0.0;
        } catch (Exception e) {
            logger.error("Error querying Prometheus for '{}': {}", query, e.getMessage());
            return 0.0;
        }
    }

    public List<UsageRecord> getAllUsageRecords() {
        return usageRecordRepository.findAll();
    }
}
