package org.example.clouddbplatform.entites;

import com.fasterxml.jackson.annotation.JsonBackReference;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;


@NoArgsConstructor
@AllArgsConstructor
@Entity
public class UsageRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "cpu_usage")
    private Double cpuUsage; // CPU cores

    @Column(name = "ram_usage")
    private Long ramUsage; // Bytes

    @Column(name = "storage_usage")
    private double storageUsage; // Bytes

    @Column(name = "timestamp")
    private LocalDateTime timestamp;

    @Column(name = "storage_used", nullable = false)
    private Long storageUsed = 0L;

    @ManyToOne
    @JoinColumn(name = "dbinstance_id", nullable = false)
    @JsonBackReference
    DBinstance database;

    // Getters and Setters


    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }


    public Double getCpuUsage() {
        return cpuUsage;
    }

    public void setCpuUsage(Double cpuUsage) {
        this.cpuUsage = cpuUsage;
    }

    public Long getRamUsage() {
        return ramUsage;
    }

    public void setRamUsage(Long ramUsage) {
        this.ramUsage = ramUsage;
    }

    public double getStorageUsage() {
        return storageUsage;
    }

    public void setStorageUsage(double storageUsage) {
        this.storageUsage = storageUsage;
    }

    public LocalDateTime getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(LocalDateTime timestamp) {
        this.timestamp = timestamp;
    }
    public void setDatabase(DBinstance database) {
        this.database = database;
    }
    public DBinstance getDatabase() {
        return database;
    }
    public double getStorageUsed() { return storageUsed; }
    public void setStorageUsed(long storageUsed) { this.storageUsed = storageUsed; }



}
