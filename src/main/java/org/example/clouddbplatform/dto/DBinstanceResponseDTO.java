package org.example.clouddbplatform.dto;
import lombok.Data;
import org.example.clouddbplatform.entites.AvailabilityZone;
import org.example.clouddbplatform.entites.DBinstance;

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
    private String firewallIp;
    private String status;
    private String createdAt;
    private String externalEndpoint;
    private String connectionString;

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
        this.firewallIp = dbInstance.getFirewallIp();
        this.status = dbInstance.getStatus().toString();
        this.createdAt = dbInstance.getCreatedAt().toString();
        this.externalEndpoint = externalEndpoint;
        this.connectionString = externalEndpoint != null
                ? "mysql -h " + externalEndpoint + " -u " + dbInstance.getDbUsername() + " -p" + dbInstance.getDbPassword() + " " + dbInstance.getName()
                : null;
    }
}