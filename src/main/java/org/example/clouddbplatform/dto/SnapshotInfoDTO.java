package org.example.clouddbplatform.dto;

public class SnapshotInfoDTO {
    private String name;
    private String createdAt1; // ISO-8601 string
    private String size;
    private String parent;

    public SnapshotInfoDTO() {}
    public SnapshotInfoDTO(String name, String createdAt, String size, String parent) {
        this.name = name; this.createdAt1 = createdAt; this.size = size; this.parent = parent;
    }
    public String getName() { return name; }
    public String getCreatedAt() { return createdAt1; }
    public String getSize() { return size; }
    public String getParent() { return parent; }
    public void setName(String v) { name = v; }
    public void setCreatedAt(String v) { createdAt1 = v; }
    public void setSize(String v) { size = v; }
    public void setParent(String v) { parent = v; }
}
