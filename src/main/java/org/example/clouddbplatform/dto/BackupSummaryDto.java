package org.example.clouddbplatform.dto;

public  class BackupSummaryDto {
    private String id;
    private String createdAt;
    private String size;
    private String status;

    public BackupSummaryDto() {}
    public BackupSummaryDto(String id, String createdAt, String size, String status) {
        this.id = id;
        this.createdAt = createdAt;
        this.size = size;
        this.status = status;
    }

    public String getId() { return id; }
    public String getCreatedAt() { return createdAt; }
    public String getSize() { return size; }
    public String getStatus() { return status; }

    public void setId(String id) { this.id = id; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
    public void setSize(String size) { this.size = size; }
    public void setStatus(String status) { this.status = status; }
}