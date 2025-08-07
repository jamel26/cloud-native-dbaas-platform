package org.example.clouddbplatform.events;

import org.springframework.context.ApplicationEvent;

public class DBinstanceDeletedEvent extends ApplicationEvent {
    private final Long instanceId;

    public DBinstanceDeletedEvent(Object source, Long instanceId) {
        super(source);
        this.instanceId = instanceId;
    }

    public Long getInstanceId() {
        return instanceId;
    }
}