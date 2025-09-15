package org.example.clouddbplatform.entites;

import com.fasterxml.jackson.annotation.*;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;



@NoArgsConstructor
@AllArgsConstructor
@Entity
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties({ "hibernateLazyInitializer", "handler" })

public class DBinstance {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Integer idDBinstance;

    @NotEmpty
    private String name;

    
    @Enumerated(EnumType.STRING)
    private DatabaseType type;

    @Enumerated(EnumType.STRING)
    private AvailabilityZone availabilityZone;

    private int storageSize;
    private int replicaCount;
    @NotEmpty
    private String dbUsername;
    @NotEmpty
    private String dbPassword;
    private boolean backupEnabled;
    @ElementCollection
    private List<String> firewallIps = new ArrayList<>();

    @Enumerated(EnumType.STRING)
    private DatabaseStatus status;

    private LocalDateTime createdAt;

    private String externalEndpoint;
    private String connectionString;
    @Column(name = "phpmyadmin_url")
    private String phpMyAdminUrl;
    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;
    @Column(name = "namespace")
    private String namespace;
    @Column(name = "max_connections")
    private Integer maxConnections = 50;

    @ManyToOne
    private Plan plan;

    @Enumerated(EnumType.STRING)
    private BillingMode billingMode = BillingMode.PAYG;

    private LocalDateTime lastInvoicedAt;
    private LocalDateTime terminatedAt;

    @Column(name = "longhorn_volume", length = 200)
    private String longhornVolume;



    // === RELATIONSHIPS ===

    @ManyToOne
    @JoinColumn(name = "user_id")
    @JsonIgnore
    private User owner;

    @ManyToMany(cascade = {CascadeType.PERSIST, CascadeType.MERGE})
    @JoinTable(
            name = "dbinstance_tag",
            joinColumns = @JoinColumn(name = "dbinstance_id"),
            inverseJoinColumns = @JoinColumn(name = "tag_id")
    )
    @JsonIgnore
    private List<Tag> tags = new ArrayList<>();



    @OneToMany(mappedBy = "database", fetch = FetchType.LAZY)
    @JsonIgnore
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

    public List<String> getFirewallIps() {
        return firewallIps;
    }
    public void setFirewallIps(List<String> firewallIps) {
        this.firewallIps = firewallIps;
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
    public String getExternalEndpoint() {
        return externalEndpoint;
    }

    public void setExternalEndpoint(String externalEndpoint) {
        this.externalEndpoint = externalEndpoint;
    }

    public String getConnectionString() {
        return connectionString;
    }

    public void setConnectionString(String connectionString) {
        this.connectionString = connectionString;
    }
    public String getPhpMyAdminUrl() {
        return phpMyAdminUrl;
    }
    public void setPhpMyAdminUrl(String phpMyAdminUrl) {
        this.phpMyAdminUrl = phpMyAdminUrl;
    }
    public LocalDateTime getDeletedAt() {
        return deletedAt;
    }
    public void setDeletedAt(LocalDateTime deletedAt) {
        this.deletedAt = deletedAt;
    }
    public String getNamespace() {
        return namespace;
    }
    public void setNamespace(String namespace) {
        this.namespace = namespace;
    }
    public List<Tag> getTags() {
        return tags;
    }

    public void setTags(List<Tag> tags) {
        this.tags = tags;
    }

    public Integer getMaxConnections() {
        return maxConnections;
    }

    public void setMaxConnections(Integer maxConnections) {
        this.maxConnections = maxConnections;
    }

    public BillingMode getBillingMode() {
        return billingMode;
    }

    public void setBillingMode(BillingMode billingMode) {
        this.billingMode = billingMode;
    }

    public Plan getPlan() {
        return plan;
    }

    public void setPlan(Plan plan) {
        this.plan = plan;
    }

    public LocalDateTime getLastInvoicedAt() {
        return lastInvoicedAt;
    }

    public void setLastInvoicedAt(LocalDateTime lastInvoicedAt) {
        this.lastInvoicedAt = lastInvoicedAt;
    }

    public LocalDateTime getTerminatedAt() {
        return terminatedAt;
    }

    public void setTerminatedAt(LocalDateTime terminatedAt) {
        this.terminatedAt = terminatedAt;
    }

    public User getOwner() {
        return owner;
    }

    public void setOwner(User owner) {
        this.owner = owner;
    }

    public List<UsageRecord> getUsageRecords() {
        return usageRecords;
    }

    public void setUsageRecords(List<UsageRecord> usageRecords) {
        this.usageRecords = usageRecords;
    }

    public String getLonghornVolume() {
        return longhornVolume;
    }

    public void setLonghornVolume(String longhornVolume) {
        this.longhornVolume = longhornVolume;
    }
}
