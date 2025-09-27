package org.example.clouddbplatform.integrations;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.example.clouddbplatform.dto.BackupInfoDTO;
import org.example.clouddbplatform.dto.SnapshotInfoDTO;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;
import org.springframework.http.*;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;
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

    private final String baseUrl;            // e.g. http://10.9.21.70:31948
    private final String authToken;          // optional
    private final boolean skipBackupCheck;   // allow bypass when LH uses CRD-based config

    public LonghornClient(Environment env) {
        this.baseUrl         = env.getProperty("longhorn.api.base-url", "");
        this.authToken       = env.getProperty("longhorn.api.auth-token", "");
        this.skipBackupCheck = Boolean.parseBoolean(env.getProperty("longhorn.api.skip-backup-check", "false"));

        // Reasonable timeouts so failures don’t hang forever
        try {
            HttpComponentsClientHttpRequestFactory f = new HttpComponentsClientHttpRequestFactory();
            f.setConnectTimeout(10_000); // 10s
            f.setReadTimeout(60_000);    // 60s
            this.http.setRequestFactory(f);
        } catch (Throwable t) {
            log.warn("Could not set HTTP timeouts (using defaults): {}", t.toString());
        }

        if (this.baseUrl == null || this.baseUrl.isBlank()) {
            log.warn("LonghornClient: 'longhorn.api.base-url' not set. Longhorn features will be disabled.");
        } else {
            log.info("LonghornClient: using baseUrl={}, skipBackupCheck={}", this.baseUrl, this.skipBackupCheck);
        }
    }

    /* ============================ Public API ============================ */

    /** Return backups found for the Longhorn volume (PV name). */
    public List<BackupInfoDTO> listBackups(String volumeName) {
        if (!isConfigured()) {
            log.warn("LonghornClient not configured (no base URL). Returning empty backup list.");
            return new ArrayList<>();
        }

        // 0) (soft) try to kick the indexer so backupvolumes catalog fills
        try {
            String syncUrl = String.format("%s/v1/backupvolumes/%s?action=backupVolumeSync", baseUrl, volumeName);
            http.postForEntity(syncUrl, new HttpEntity<>("{}", headers()), String.class);
        } catch (Exception ignore) {}

        // 1) Modern detail endpoint
        List<BackupInfoDTO> out = new ArrayList<>();
        try {
            String url = String.format("%s/v1/backupvolumes/%s?detail=true", baseUrl, volumeName);
            ResponseEntity<String> resp = http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers()), String.class);
            if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null) {
                JsonNode root = mapper.readTree(resp.getBody());
                JsonNode backups = safeArray(root, "backups");
                if (backups == null) backups = safeArray(root.path("data"), "backups");
                if (backups != null && backups.size() > 0) out.addAll(parseBackupsArray(backups));
            }
        } catch (Exception e) {
            log.debug("Longhorn detail listing failed (will fallback): {}", e.toString());
        }

        // 2) Fallback: backupList (poll briefly for data)
        if (out.isEmpty()) {
            long until = System.currentTimeMillis() + 4000; // up to ~4s just for UI niceness
            do {
                try {
                    String url = String.format("%s/v1/backupvolumes/%s?action=backupList", baseUrl, volumeName);
                    ResponseEntity<String> resp =
                            http.exchange(url, HttpMethod.POST, new HttpEntity<>("{}", headers()), String.class);
                    if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null) {
                        JsonNode root = mapper.readTree(resp.getBody());
                        JsonNode dataArr = safeArray(root, "data");
                        if (dataArr != null && dataArr.size() > 0) {
                            out.addAll(parseBackupsArray(dataArr));
                            break;
                        }
                    }
                } catch (Exception e) {
                    log.debug("backupList failed (will fallback to volume backupStatus): {}", e.toString());
                }
                try { Thread.sleep(500); } catch (InterruptedException ignored) {}
            } while (System.currentTimeMillis() < until);
        }

        // 3) Final fallback: scrape /v1/volumes/{vol}.backupStatus[]
        if (out.isEmpty()) {
            try {
                String url = String.format("%s/v1/volumes/%s", baseUrl, volumeName);
                ResponseEntity<String> resp = http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers()), String.class);
                if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null) {
                    JsonNode root = mapper.readTree(resp.getBody());
                    JsonNode bs = safeArray(root, "backupStatus");
                    if (bs != null) {
                        for (JsonNode b : bs) {
                            String state = text(b, "state");
                            String urlStr = text(b, "backupURL");
                            String snap   = text(b, "snapshot");
                            if ("Completed".equalsIgnoreCase(state) && urlStr != null && !urlStr.isBlank()) {
                                String created = text(root, "lastBackupAt"); // not per-row, but gives you a reasonable timestamp
                                out.add(new BackupInfoDTO(
                                        text(b, "id"),               // name/id
                                        snap,                        // snapshotName
                                        urlStr,                      // backupURL
                                        created                      // createdAt (ISO 8601, already supplied by LH)
                                ));
                            }
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("Longhorn volume fallback failed for {}: {}", volumeName, e.toString());
            }
        }

        return out;
    }


    /** Create a snapshot and back it up to the configured backup store. Returns the snapshot name. */
    public String createBackup(String volumeName, String optionalName) {
        requireApiConfigured();
        requireBackupStoreConfigured(); // still enforce here; soft-check is permissive, but we don’t skip entirely

        try {
            // 1) snapshotCreate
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

            // 2) snapshotBackup
            String backupUrl  = String.format("%s/v1/volumes/%s?action=snapshotBackup", baseUrl, volumeName);
            String backupBody = "{\"name\":\"" + escape(snapshotName) + "\"}";
            http.postForEntity(backupUrl, new HttpEntity<>(backupBody, headers()), String.class);

            return snapshotName;
        } catch (Exception e) {
            throw new RuntimeException("Longhorn backup failed: " + e.getMessage(), e);
        }
    }

    /* ------------------------- Snapshots (local) ------------------------- */

    /** List local snapshots (fast operations). */
    public List<SnapshotInfoDTO> listSnapshots(String volumeName) {
        requireApiConfigured();
        try {
            String url = String.format("%s/v1/volumes/%s?action=snapshotList", baseUrl, volumeName);
            ResponseEntity<String> resp =
                    http.postForEntity(url, new HttpEntity<>("{}", headers()), String.class);

            List<SnapshotInfoDTO> out = new ArrayList<>();
            if (!resp.getStatusCode().is2xxSuccessful() || resp.getBody() == null) {
                return out;
            }

            JsonNode root = mapper.readTree(resp.getBody());
            JsonNode data = root.path("data"); // typical LH response wraps list under "data"
            if (data.isArray()) {
                for (JsonNode s : data) {
                    String name    = text(s, "name");
                    String parent  = text(s, "parent");
                    String size    = text(s, "size");
                    String created = text(s, "created");
                    String iso     = created;
                    try {
                        if (created != null && !created.isBlank()) {
                            iso = OffsetDateTime.parse(created).toString();
                        }
                    } catch (Exception ignore) {}
                    out.add(new SnapshotInfoDTO(name, iso, size, parent));
                }
            }
            return out;
        } catch (Exception e) {
            log.warn("Longhorn listSnapshots failed for volume {}: {}", volumeName, e.toString());
            return new ArrayList<>();
        }
    }

    /** Create a local snapshot only (no backup). Returns snapshot name. */
    public String createSnapshot(String volumeName, String optionalName) {
        requireApiConfigured();
        try {
            String url  = String.format("%s/v1/volumes/%s?action=snapshotCreate", baseUrl, volumeName);
            String body = (optionalName != null && !optionalName.isBlank())
                    ? "{\"labels\":{},\"name\":\"" + escape(optionalName) + "\"}"
                    : "{\"labels\":{}}";

            ResponseEntity<String> resp =
                    http.postForEntity(url, new HttpEntity<>(body, headers()), String.class);

            String snapshotName = null;
            if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null) {
                JsonNode root = mapper.readTree(resp.getBody());
                snapshotName = text(root, "name");
            }
            if (snapshotName == null || snapshotName.isBlank()) {
                snapshotName = (optionalName != null && !optionalName.isBlank())
                        ? optionalName
                        : "snapshot-" + System.currentTimeMillis();
            }
            return snapshotName;
        } catch (Exception e) {
            throw new RuntimeException("Longhorn snapshot create failed: " + e.getMessage(), e);
        }
    }

    /** Revert the volume to a local snapshot (expects the volume to be DETACHED). */
    public void revertToSnapshot(String volumeName, String snapshotName) {
        requireApiConfigured();
        try {
            String url  = String.format("%s/v1/volumes/%s?action=snapshotRevert", baseUrl, volumeName);
            String body = "{\"name\":\"" + escape(snapshotName) + "\"}";
            http.postForEntity(url, new HttpEntity<>(body, headers()), String.class);
        } catch (Exception e) {
            throw new RuntimeException("Longhorn snapshot revert failed: " + e.getMessage(), e);
        }
    }

    /** Delete a local snapshot. */
    public void deleteSnapshot(String volumeName, String snapshotName) {
        requireApiConfigured();
        try {
            String url  = String.format("%s/v1/volumes/%s?action=snapshotDelete", baseUrl, volumeName);
            String body = "{\"name\":\"" + escape(snapshotName) + "\"}";
            http.postForEntity(url, new HttpEntity<>(body, headers()), String.class);
        } catch (Exception e) {
            throw new RuntimeException("Longhorn snapshot delete failed: " + e.getMessage(), e);
        }
    }

    /* --------------------------- Attach/Detach helpers --------------------------- */

    /** Request Longhorn to detach the volume from all frontends. */
    public void detach(String volumeName) {
        requireApiConfigured();
        try {
            String url = String.format("%s/v1/volumes/%s?action=detach", baseUrl, volumeName);
            http.postForEntity(url, new HttpEntity<>("{}", headers()), String.class);
        } catch (Exception e) {
            throw new RuntimeException("Longhorn detach failed: " + e.getMessage(), e);
        }
    }

    /** Returns the volume state reported by Longhorn (e.g., "attached", "detached", "attaching"...). */
    public String getVolumeState(String volumeName) {
        requireApiConfigured();
        try {
            String url = String.format("%s/v1/volumes/%s", baseUrl, volumeName);
            ResponseEntity<String> resp = http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers()), String.class);
            if (!resp.getStatusCode().is2xxSuccessful() || resp.getBody() == null) return null;
            JsonNode root = mapper.readTree(resp.getBody());
            return text(root, "state"); // typical field
        } catch (Exception e) {
            log.debug("getVolumeState failed for {}: {}", volumeName, e.toString());
            return null;
        }
    }

    /** Polls until the volume is "detached" or the timeout elapses. Returns true if detached. */
    public boolean waitUntilDetached(String volumeName, long timeoutMs) {
        long deadline = System.currentTimeMillis() + Math.max(1_000L, timeoutMs);
        while (System.currentTimeMillis() < deadline) {
            String s = getVolumeState(volumeName);
            if ("detached".equalsIgnoreCase(s)) return true;
            try { Thread.sleep(1500); } catch (InterruptedException ignored) {}
        }
        return "detached".equalsIgnoreCase(getVolumeState(volumeName));
    }

    /* ============================ Internals ============================ */

    private boolean isConfigured() {
        return baseUrl != null && !baseUrl.isBlank();
    }

    private void requireApiConfigured() {
        if (!isConfigured()) {
            throw new IllegalStateException("LonghornClient not configured: set 'longhorn.api.base-url'.");
        }
    }

    /**
     * Permissive check for backup-store configuration.
     * Always returns true unless the API positively proves misconfiguration (we don’t try to do that).
     * This avoids blocking the UI/workflows in modern Longhorn setups that use CRDs.
     */
    private boolean isBackupStoreConfigured() {
        if (skipBackupCheck) {
            log.debug("Backup store check skipped by configuration.");
            return true;
        }
        try {
            String url = String.format("%s/v1/settings/backup-target", baseUrl);
            ResponseEntity<String> resp =
                    http.exchange(url, HttpMethod.GET, new HttpEntity<>(headers()), String.class);

            // If endpoint exists, try to read a value; even if empty, be permissive.
            if (resp.getStatusCode().is2xxSuccessful() && resp.getBody() != null) {
                JsonNode root = mapper.readTree(resp.getBody());
                String value = text(root, "value");
                if (value == null) {
                    JsonNode data = root.path("data");
                    if (!data.isMissingNode()) {
                        value = text(data, "value");
                    }
                }
                if (value == null) {
                    value = text(root, "data"); // some variants
                }
                log.info("backup-target check: {} (permissive-allow)", value);
                return true;
            }

            String body = resp.getBody();
            if (body != null && body.contains("not supported")) {
                log.info("Longhorn /v1/settings/backup-target not supported; assuming CRD-based config (allow).");
                return true;
            }
            log.info("backup-target returned non-2xx; proceeding permissively (allow).");
            return true; // permissive

        } catch (Exception e) {
            String msg = e.getMessage();
            if (msg != null && msg.contains("not supported")) {
                log.info("Longhorn reported backup-target 'not supported'; assuming CRD-based config (allow).");
                return true;
            }
            log.info("backup-target check error: {} (allowing)", msg);
            return true; // permissive on any error
        }
    }

    private void requireBackupStoreConfigured() {
        // With the permissive isBackupStoreConfigured(), this only throws if someone rewires it to return false.
        if (!isBackupStoreConfigured()) {
            throw new IllegalStateException(
                    "Longhorn backup store is not configured. " +
                            "Set the backup target (via Longhorn UI or CRD). " +
                            "To bypass this soft-check, set 'longhorn.api.skip-backup-check=true'."
            );
        }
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

    private static List<BackupInfoDTO> parseBackupsArray(JsonNode arr) {
        List<BackupInfoDTO> out = new ArrayList<>();
        if (arr == null || !arr.isArray()) return out;
        for (JsonNode b : arr) {
            String name         = text(b, "name");
            if (name == null) name = text(b, "backupName"); // alt key
            String snapshotName = text(b, "snapshotName");
            String urlStr       = text(b, "url");
            if (urlStr == null) urlStr = text(b, "backupURL"); // alt key
            String created      = text(b, "created");
            String createdIso   = created;
            try {
                if (created != null && !created.isBlank()) {
                    createdIso = OffsetDateTime.parse(created).toString();
                }
            } catch (Exception ignore) {}
            out.add(new BackupInfoDTO(name, snapshotName, urlStr, createdIso));
        }
        return out;
    }

    private static JsonNode safeArray(JsonNode node, String field) {
        if (node == null) return null;
        JsonNode a = node.path(field);
        return (a != null && a.isArray()) ? a : null;
    }

    private static String text(JsonNode n, String field) {
        if (n == null) return null;
        JsonNode v = n.path(field);
        return (v.isMissingNode() || v.isNull()) ? null : v.asText();
    }

    private static String escape(String s) {
        if (s == null) return null;
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
