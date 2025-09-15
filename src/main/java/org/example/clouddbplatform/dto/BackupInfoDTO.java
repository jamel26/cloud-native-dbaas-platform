package org.example.clouddbplatform.dto;

import lombok.Builder;

@Builder
public class BackupInfoDTO {
    private String name;
    private String snapshotName;
    private String url;
    private String createdAt;

    public BackupInfoDTO() {}
    public BackupInfoDTO(String name, String snapshotName, String url, String createdAt) {
        this.name = name; this.snapshotName = snapshotName; this.url = url; this.createdAt = createdAt;
    }

    public String getName() { return name; }
    public String getSnapshotName() { return snapshotName; }
    public String getUrl() { return url; }
    public String getCreatedAt() { return createdAt; }

    public void setName(String name) { this.name = name; }
    public void setSnapshotName(String snapshotName) { this.snapshotName = snapshotName; }
    public void setUrl(String url) { this.url = url; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
}
