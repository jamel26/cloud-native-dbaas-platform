package org.example.clouddbplatform.dto;

public class BackupSettingsRequest {
    public Boolean enabled;   // true/false, optional
    public String  cron;      // e.g. "0 2 * * *", optional
    public Integer retain;

    public Boolean getEnabled() {
        return enabled;
    }

    public void setEnabled(Boolean enabled) {
        this.enabled = enabled;
    }

    public String getCron() {
        return cron;
    }

    public void setCron(String cron) {
        this.cron = cron;
    }

    public Integer getRetain() {
        return retain;
    }

    public void setRetain(Integer retain) {
        this.retain = retain;
    }
}
