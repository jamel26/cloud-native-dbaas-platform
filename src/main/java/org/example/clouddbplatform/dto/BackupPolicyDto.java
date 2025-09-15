package org.example.clouddbplatform.dto;

public class BackupPolicyDto {
    private boolean enabled;
    private String cron;
    private Integer retain;

    public BackupPolicyDto(boolean enabled, String cron, Integer retain) {
        this.enabled = enabled;
        this.cron = cron;
        this.retain = retain;
    }

    public boolean isEnabled() { return enabled; }
    public String getCron() { return cron; }
    public Integer getRetain() { return retain; }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public void setCron(String cron) {
        this.cron = cron;
    }

    public void setRetain(Integer retain) {
        this.retain = retain;
    }
}