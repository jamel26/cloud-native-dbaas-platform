package org.example.clouddbplatform.dto;

import lombok.Data;
import org.example.clouddbplatform.entites.AvailabilityZone;
import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.DatabaseType;

import java.util.List;

@Data
public class DBinstanceResponseDTO {
    private Long idDBinstance;
    private String name;
    private String type;
    private String dbUsername;
    private String dbPassword; // TODO: remove later for security
    private Integer replicaCount;
    private Integer storageSize;
    private AvailabilityZone availabilityZone;
    private Boolean backupEnabled;
    private List<String> firewallIps;
    private String status;
    private String createdAt;

    private String externalEndpoint; // prefer value from entity/service
    private String serverHost;
    private String serverPort;
    private String serverHostPort;

    /**
     * Prefer the connectionString already set by the service (e.g., in-cluster DNS),
     * fallback to a safe default if it’s missing.
     */
    private String connectionString;

    // Prefer value precomputed and stored by the service
    private String phpMyAdminUrl;

    private Integer maxConnections;
    private String namespace;

    public DBinstanceResponseDTO(DBinstance dbInstance, String externalEndpointFromService) {
        this.idDBinstance     = dbInstance.getIdDBinstance().longValue();
        this.name             = dbInstance.getName();
        this.type             = dbInstance.getType().toString();
        this.dbUsername       = dbInstance.getDbUsername();
        this.dbPassword       = dbInstance.getDbPassword();
        this.replicaCount     = dbInstance.getReplicaCount();
        this.storageSize      = dbInstance.getStorageSize();
        this.availabilityZone = dbInstance.getAvailabilityZone();
        this.backupEnabled    = dbInstance.isBackupEnabled();
        this.firewallIps      = dbInstance.getFirewallIps();
        this.status           = dbInstance.getStatus().toString();
        this.createdAt        = dbInstance.getCreatedAt() != null ? dbInstance.getCreatedAt().toString() : null;
        this.maxConnections   = dbInstance.getMaxConnections();
        this.namespace        = dbInstance.getNamespace();

        // Prefer what the service/entity has; fall back to the constructor arg; else null
        String ext = firstNonBlank(dbInstance.getExternalEndpoint(), externalEndpointFromService);
        this.externalEndpoint = ext;

        // Derive host/port only for UI convenience
        if (ext != null && !ext.isBlank()) {
            String[] parts = ext.split(":");
            String defaultPort = (dbInstance.getType() == DatabaseType.POSTGRESQL) ? "5432" : "3306";
            this.serverHost = parts.length >= 1 ? parts[0] : null;
            this.serverPort = (parts.length >= 2 && parts[1] != null && !parts[1].isBlank()) ? parts[1] : defaultPort;
            this.serverHostPort = (serverHost != null && serverPort != null) ? serverHost + ":" + serverPort : null;
        } else {
            this.serverHost = null;
            this.serverPort = null;
            this.serverHostPort = null;
        }

        // Use the connectionString prepared by the service (DNS form). Fallback if missing.
        if (dbInstance.getConnectionString() != null && !dbInstance.getConnectionString().isBlank()) {
            this.connectionString = dbInstance.getConnectionString();
        } else {
            String ns = (this.namespace != null && !this.namespace.isBlank()) ? this.namespace : "default";
            String servicePort = (dbInstance.getType() == DatabaseType.POSTGRESQL) ? "5432" : "3306";
            this.connectionString = String.format("%s.%s.svc.cluster.local:%s", dbInstance.getName(), ns, servicePort);
        }

        // Prefer phpMyAdmin URL prepared by the service (so the base URL is configurable)
        this.phpMyAdminUrl = dbInstance.getPhpMyAdminUrl();
    }

    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) return a;
        if (b != null && !b.isBlank()) return b;
        return null;
    }
}
