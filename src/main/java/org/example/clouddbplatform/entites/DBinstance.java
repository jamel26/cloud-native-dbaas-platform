package org.example.clouddbplatform.entites;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.List;


@Setter
@Getter
@NoArgsConstructor
@AllArgsConstructor
@Entity
public class DBinstance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer idDBinstance;
    private String name;

    @Enumerated(EnumType.STRING)
    private DatabaseType type;

    @Enumerated(EnumType.STRING)
    private AvailabilityZone availabilityZone;

    private int storageSize;
    private int replicaCount;
    private String dbUsername;
    private String dbPassword;
    private boolean backupEnabled;
    private String firewallIp;

    @Enumerated(EnumType.STRING)
    private DatabaseStatus status;

    private LocalDateTime createdAt;

    // === RELATIONSHIPS ===

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User owner;

    @ManyToMany
    @JoinTable(
            name = "dbinstance_tag",
            joinColumns = @JoinColumn(name = "dbinstance_id"),
            inverseJoinColumns = @JoinColumn(name = "tag_id")
    )
    private List<Tag> tags;

    @OneToMany(mappedBy = "database", cascade = CascadeType.ALL)
    private List<UsageRecord> usageRecords;
    // --- Getters and Setters ---

    public Integer getIdDBinstance() {
        return idDBinstance;
    }

    public void setIdDBinstance(Integer idDBinstance) {
        this.idDBinstance = idDBinstance;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public DatabaseType getType() {
        return type;
    }

    public void setType(DatabaseType type) {
        this.type = type;
    }

    public AvailabilityZone getAvailabilityZone() {
        return availabilityZone;
    }

    public void setAvailabilityZone(AvailabilityZone availabilityZone) {
        this.availabilityZone = availabilityZone;
    }

    public int getStorageSize() {
        return storageSize;
    }

    public void setStorageSize(int storageSize) {
        this.storageSize = storageSize;
    }

    public int getReplicaCount() {
        return replicaCount;
    }

    public void setReplicaCount(int replicaCount) {
        this.replicaCount = replicaCount;
    }

    public String getDbUsername() {
        return dbUsername;
    }

    public void setDbUsername(String dbUsername) {
        this.dbUsername = dbUsername;
    }

    public String getDbPassword() {
        return dbPassword;
    }

    public void setDbPassword(String dbPassword) {
        this.dbPassword = dbPassword;
    }

    public boolean isBackupEnabled() {
        return backupEnabled;
    }

    public void setBackupEnabled(boolean backupEnabled) {
        this.backupEnabled = backupEnabled;
    }

    public String getFirewallIp() {
        return firewallIp;
    }

    public void setFirewallIp(String firewallIp) {
        this.firewallIp = firewallIp;
    }

    public DatabaseStatus getStatus() {
        return status;
    }

    public void setStatus(DatabaseStatus status) {
        this.status = status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = createdAt;
    }

}
