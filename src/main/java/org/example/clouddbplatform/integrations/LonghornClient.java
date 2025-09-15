package org.example.clouddbplatform.integrations;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clouddbplatform.dto.BackupInfoDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;

@Component
public class LonghornClient {

    private static final Logger log = LoggerFactory.getLogger(LonghornClient.class);

    private final RestTemplate http = new RestTemplate();
    private final ObjectMapper mapper = new ObjectMapper();

    private final String baseUrl;   // e.g. http://longhorn-frontend.longhorn-system:80 or NodePort URL
    private final String authToken; // optional

    public LonghornClient(Environment env) {
        // Safe defaults: empty strings (no placeholder resolution errors)
        this.baseUrl   = env.getProperty("longhorn.api.base-url", "");
        this.authToken = env.getProperty("longhorn.api.auth-token", "");
        if (this.baseUrl.isBlank()) {
            log.warn("LonghornClient: 'longhorn.api.base-url' not set. Longhorn features will be disabled.");
        } else {
            log.info("LonghornClient: using baseUrl={}", this.baseUrl);
        }
    }

    private boolean isConfigured() {
        return baseUrl != null && !baseUrl.isBlank();
    }

    private HttpHeaders headers() {
        HttpHeaders h = new HttpHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        h.setAccept(List.of(MediaType.APPLICATION_JSON));
        if (authToken != null && !authToken.isBlank()) {
            h.setBearerAuth(authToken);
        }
        return h;
    }

    /** List backups for a Longhorn volume (volumeName == PV name). */
    public List<BackupInfoDTO> listBackups(String volumeName) {
        if (!isConfigured()) {
            log.warn("LonghornClient not configured. Returning empty backup list.");
            return List.of();
        }
        try {
            String url = String.format("%s/v1/backupvolumes/%s?detail=true", baseUrl, volumeName);
            ResponseEntity<String> resp = http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers()), String.class);
            if (!resp.getStatusCode().is2xxSuccessful() || resp.getBody() == null) return List.of();

            JsonNode root = mapper.readTree(resp.getBody());
            JsonNode backups = root.path("backups");
            if (backups.isMissingNode() || !backups.isArray()) {
                backups = root.path("data").path("backups"); // some LH versions wrap under data
            }

            List<BackupInfoDTO> out = new ArrayList<>();
            if (backups.isArray()) {
                for (JsonNode b : backups) {
                    String name         = text(b, "name");
                    String snapshotName = text(b, "snapshotName");
                    String urlStr       = text(b, "url");
                    String created      = text(b, "created");
                    String createdIso   = created;
                    try { if (created != null) createdIso = OffsetDateTime.parse(created).toString(); } catch (Exception ignore) {}
                    out.add(new BackupInfoDTO(name, snapshotName, urlStr, createdIso));
                }
            }
            return out;
        } catch (Exception e) {
            log.warn("Longhorn listBackups failed for volume {}: {}", volumeName, e.getMessage());
            return List.of();
        }
    }

    /** Create a snapshot then back it up to the backupstore. Returns the snapshot name used. */
    public String createBackup(String volumeName, String optionalName) {
        if (!isConfigured()) {
            throw new IllegalStateException("LonghornClient not configured: set 'longhorn.api.base-url'.");
        }
        try {
            // 1) snapshot create
            String createUrl  = String.format("%s/v1/volumes/%s?action=snapshotCreate", baseUrl, volumeName);
            String createBody = (optionalName != null && !optionalName.isBlank())
                    ? "{\"labels\":{},\"name\":\"" + escape(optionalName) + "\"}"
                    : "{\"labels\":{}}";
            ResponseEntity<String> createResp =
                    http.postForEntity(createUrl, new HttpEntity<>(createBody, headers()), String.class);

            String snapshotName = null;
            if (createResp.getStatusCode().is2xxSuccessful() && createResp.getBody() != null) {
                JsonNode root = mapper.readTree(createResp.getBody());
                snapshotName = text(root, "name");
            }
            if (snapshotName == null || snapshotName.isBlank()) {
                snapshotName = (optionalName != null && !optionalName.isBlank())
                        ? optionalName
                        : "snapshot-" + System.currentTimeMillis();
            }

            // 2) snapshot backup
            String backupUrl  = String.format("%s/v1/volumes/%s?action=snapshotBackup", baseUrl, volumeName);
            String backupBody = "{\"name\":\"" + escape(snapshotName) + "\"}";
            http.postForEntity(backupUrl, new HttpEntity<>(backupBody, headers()), String.class);

            return snapshotName;
        } catch (Exception e) {
            throw new RuntimeException("Longhorn backup failed: " + e.getMessage(), e);
        }
    }

    private static String text(JsonNode n, String field) {
        JsonNode v = n.path(field);
        return (v.isMissingNode() || v.isNull()) ? null : v.asText();
    }

    private static String escape(String s) {
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
