package org.example.clouddbplatform.services;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clouddbplatform.Repositories.UsageRecordRepository;
import org.example.clouddbplatform.dto.UsageSummaryDTO;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.UsageRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.*;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.net.URI;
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
                double cpuUsage = getCpuUsage(instance);
                long ramUsage = getRamUsage(instance);
                long storageUsed = getStorageUsed(instance);

                double storageSizeBytes = instance.getStorageSize() * 1_073_741_824.0;
                double storageUsage = storageSizeBytes > 0 ? (storageUsed / storageSizeBytes) * 100 : 0.0;

                UsageRecord record = new UsageRecord();
                record.setDatabase(instance);
                record.setTimestamp(LocalDateTime.now());
                record.setCpuUsage(cpuUsage);
                record.setRamUsage(ramUsage);
                record.setStorageUsed(storageUsed);
                record.setStorageUsage(storageUsage);

                usageRecordRepository.save(record);
                logger.info("Metrics collected for instance: {}", instance.getName());

            } catch (Exception e) {
                logger.error("Failed to collect metrics for instance {}: {}", instance.getName(), e.getMessage(), e);
            }
        }
    }

    public List<UsageRecord> getRecordsByInstanceName(String instanceName) {
        return usageRecordRepository.findByDatabase_Name(instanceName);
    }

    public List<UsageRecord> getAllUsageRecords() {
        return usageRecordRepository.findAll();
    }

    public List<UsageRecord> getRecordsByInstanceNameAndRange(String instanceName, LocalDateTime start, LocalDateTime end) {
        return usageRecordRepository.findByDatabase_NameAndTimestampBetween(instanceName, start, end);
    }

    private double getCpuUsage(DBinstance instance) {
        String sanitized = instance.getName().replaceAll("[^a-zA-Z0-9-]", "");
        String namespace = instance.getNamespace() != null ? instance.getNamespace() : "default";
        String query = String.format(
                "sum(rate(container_cpu_usage_seconds_total{pod=~\"%s.*\", namespace=\"%s\"}[5m]))",
                sanitized, namespace
        );
        return queryPrometheus(query);
    }

    private long getRamUsage(DBinstance instance) {
        String sanitized = instance.getName().replaceAll("[^a-zA-Z0-9-]", "");
        String namespace = instance.getNamespace() != null ? instance.getNamespace() : "default";
        String query = String.format(
                "sum(container_memory_working_set_bytes{pod=~\"%s.*\", namespace=\"%s\"})",
                sanitized, namespace
        );
        return (long) queryPrometheus(query);
    }

    private long getStorageUsed(DBinstance instance) {
        String sanitized = instance.getName().replaceAll("[^a-zA-Z0-9-]", "");
        String namespace = instance.getNamespace() != null ? instance.getNamespace() : "default";
        String query = String.format(
                "kubelet_volume_stats_used_bytes{persistentvolumeclaim=\"%s-pvc\", namespace=\"%s\"}",
                sanitized, namespace
        );
        return (long) queryPrometheus(query);
    }


    private double queryPrometheus(String query) {
        try {
            String encodedQuery = URLEncoder.encode(query, StandardCharsets.UTF_8.toString());
            URI uri = new URI(prometheusUrl + "/api/v1/query?query=" + encodedQuery);

            HttpHeaders headers = new HttpHeaders();
            headers.set("Accept", MediaType.APPLICATION_JSON_VALUE);
            HttpEntity<String> entity = new HttpEntity<>(headers);

            ResponseEntity<String> response = restTemplate.exchange(uri, HttpMethod.GET, entity, String.class);

            if (!response.getStatusCode().is2xxSuccessful()) {
                logger.error("Prometheus query failed: HTTP {} - Body: {}", response.getStatusCode(), response.getBody());
                return 0.0;
            }

            JsonNode root = objectMapper.readTree(response.getBody());
            JsonNode results = root.path("data").path("result");

            if (results.isArray() && results.size() > 0) {
                JsonNode valueNode = results.get(0).path("value");
                if (valueNode.isArray() && valueNode.size() == 2) {
                    String valueStr = valueNode.get(1).asText();
                    try {
                        double value = Double.parseDouble(valueStr);
                        if (Double.isNaN(value) || Double.isInfinite(value)) {
                            logger.warn("Prometheus returned NaN or Infinite for query: {}", query);
                            return 0.0;
                        }
                        return value;
                    } catch (NumberFormatException e) {
                        logger.warn("Unable to parse Prometheus result: {} for query: {}", valueStr, query);
                        return 0.0;
                    }
                }
            }

            logger.warn("Prometheus returned no result for query: {}", query);
            return 0.0;

        } catch (Exception e) {
            logger.error("Prometheus query failed for '{}': {}", query, e.getMessage(), e);
            return 0.0;
        }
    }

    public UsageSummaryDTO getAggregatedUsage(String instanceName, LocalDateTime start, LocalDateTime end) {
        List<UsageRecord> records = usageRecordRepository.findByDatabase_NameAndTimestampBetween(instanceName, start, end);
        if (records.isEmpty()) return new UsageSummaryDTO(instanceName, 0, 0, 0, 0);

        double totalCpu = 0;
        long totalRam = 0;
        long totalStorage = 0;
        double totalPercentage = 0;

        for (UsageRecord record : records) {
            totalCpu += record.getCpuUsage();
            totalRam += record.getRamUsage();
            totalStorage += record.getStorageUsed();
            totalPercentage += record.getStorageUsage();
        }

        int count = records.size();
        logger.info("Aggregated metrics for {}: CPU={} RAM={} Storage={} Usage%={}",
                instanceName, totalCpu / count, totalRam, totalStorage, totalPercentage / count);

        return new UsageSummaryDTO(
                instanceName,
                totalCpu / count,
                totalRam,
                totalStorage,
                totalPercentage / count
        );
    }
}
