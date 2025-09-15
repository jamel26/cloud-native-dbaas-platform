package org.example.clouddbplatform.dto;

import lombok.Data;
import org.example.clouddbplatform.entites.AvailabilityZone;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.DatabaseType;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Data
public class DBinstanceResponseDTO {
    private Long idDBinstance;
    private String name;
    private String type;
    private String dbUsername;
    private String dbPassword; // NOTE: still present to avoid breaking your current edit form
    private Integer replicaCount;
    private Integer storageSize;
    private AvailabilityZone availabilityZone;
    private Boolean backupEnabled;
    private List<String> firewallIps;
    private String status;
    private String createdAt;

    private String externalEndpoint;
    private String serverHost;       // NEW
    private String serverPort;       // NEW
    private String serverHostPort;   // NEW

    private String connectionString;
    private String phpMyAdminUrl;
    private Integer maxConnections;
    private String namespace;

    public DBinstanceResponseDTO(DBinstance dbInstance, String externalEndpoint) {
        this.idDBinstance     = dbInstance.getIdDBinstance().longValue();
        this.name             = dbInstance.getName();
        this.type             = dbInstance.getType().toString();
        this.dbUsername       = dbInstance.getDbUsername();
        this.dbPassword       = dbInstance.getDbPassword(); // consider removing for security later
        this.replicaCount     = dbInstance.getReplicaCount();
        this.storageSize      = dbInstance.getStorageSize();
        this.availabilityZone = dbInstance.getAvailabilityZone();
        this.backupEnabled    = dbInstance.isBackupEnabled();
        this.firewallIps      = dbInstance.getFirewallIps();
        this.status           = dbInstance.getStatus().toString();
        this.createdAt        = dbInstance.getCreatedAt() != null ? dbInstance.getCreatedAt().toString() : null;
        this.maxConnections   = dbInstance.getMaxConnections();
        this.namespace        = dbInstance.getNamespace();

        this.externalEndpoint = externalEndpoint;

        // --- Derive host/port from externalEndpoint ---
        String host = null;
        String port = null;
        if (externalEndpoint != null && !externalEndpoint.isBlank()) {
            String[] parts = externalEndpoint.split(":");
            host = parts.length >= 1 ? parts[0] : null;
            // default port by engine if missing
            String defaultPort = (dbInstance.getType() == DatabaseType.POSTGRESQL) ? "5432" : "3306";
            port = (parts.length >= 2 && parts[1] != null && !parts[1].isBlank()) ? parts[1] : defaultPort;
        }
        this.serverHost     = host;
        this.serverPort     = port;
        this.serverHostPort = (host != null && port != null) ? host + ":" + port : null;

        // --- Build connection string (no password inline) ---
        if (host != null && port != null) {
            if (dbInstance.getType() == DatabaseType.POSTGRESQL) {
                this.connectionString = String.format(
                        "psql -h %s -p %s -U %s -d %s",
                        host, port, dbInstance.getDbUsername(), dbInstance.getName()
                );
            } else {
                this.connectionString = String.format(
                        "mysql -h %s -P %s -u %s -p -D %s",
                        host, port, dbInstance.getDbUsername(), dbInstance.getName()
                );
            }
        }

        // --- phpMyAdmin URL (for MySQL) including server & port ---
        if (host != null && port != null && dbInstance.getType() == DatabaseType.MYSQL) {
            // keep your current base; you can move this to a Spring property and set it on the entity in the service
            String base = "http://10.9.21.70:30081";
            String qs = String.format(
                    "index.php?server=%s&port=%s&db=%s&pma_username=%s",
                    URLEncoder.encode(host, StandardCharsets.UTF_8),
                    URLEncoder.encode(port, StandardCharsets.UTF_8),
                    URLEncoder.encode(dbInstance.getName(), StandardCharsets.UTF_8),
                    URLEncoder.encode(dbInstance.getDbUsername(), StandardCharsets.UTF_8)
            );
            this.phpMyAdminUrl = base + "/" + qs;
        } else {
            this.phpMyAdminUrl = null;
        }
    }
}
