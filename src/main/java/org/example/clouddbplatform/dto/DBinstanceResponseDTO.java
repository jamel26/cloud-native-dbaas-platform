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
    private String dbPassword;
    private Integer replicaCount;
    private Integer storageSize;
    private AvailabilityZone availabilityZone;
    private Boolean backupEnabled;
    private List<String> firewallIps;
    private String status;
    private String createdAt;
    private String externalEndpoint;
    private String connectionString;
    private String phpMyAdminUrl;
    private Integer maxConnections;
    private String namespace;

    public DBinstanceResponseDTO(DBinstance dbInstance, String externalEndpoint) {
        this.idDBinstance = dbInstance.getIdDBinstance().longValue();
        this.name = dbInstance.getName();
        this.type = dbInstance.getType().toString();
        this.dbUsername = dbInstance.getDbUsername();
        this.dbPassword = dbInstance.getDbPassword();
        this.replicaCount = dbInstance.getReplicaCount();
        this.storageSize = dbInstance.getStorageSize();
        this.availabilityZone = dbInstance.getAvailabilityZone();
        this.backupEnabled = dbInstance.isBackupEnabled();
        this.firewallIps = dbInstance.getFirewallIps();
        this.status = dbInstance.getStatus().toString();
        this.createdAt = dbInstance.getCreatedAt().toString();
        this.externalEndpoint = externalEndpoint;
        this.maxConnections = dbInstance.getMaxConnections();
        this.namespace = dbInstance.getNamespace();

        // Build connection string
        if (externalEndpoint != null) {
            String host = externalEndpoint.split(":")[0];
            if (dbInstance.getType() == DatabaseType.POSTGRESQL) {
                this.connectionString = String.format("psql -h %s -U %s -d %s", host, dbInstance.getDbUsername(), dbInstance.getName());
            } else {
                this.connectionString = String.format("mysql -h %s -u %s -p%s %s", host, dbInstance.getDbUsername(), dbInstance.getDbPassword(), dbInstance.getName());
            }
        }

        // Build phpMyAdmin URL (only for MySQL)
        if (externalEndpoint != null && dbInstance.getType() == DatabaseType.MYSQL) {
            this.phpMyAdminUrl = "http://10.9.21.70:30081/index.php?db=" + dbInstance.getName() + "&pma_username=" + dbInstance.getDbUsername();
        } else {
            this.phpMyAdminUrl = null;
        }
    }
}
