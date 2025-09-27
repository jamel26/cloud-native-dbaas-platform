package org.example.clouddbplatform.events;

import org.springframework.context.ApplicationEvent;

public class UserApprovedEvent extends ApplicationEvent {

    private final Long userId;

    public UserApprovedEvent(Object source, Long userId) {
        super(source);
        this.userId = userId;
    }

    public Long getUserId() {
        return userId;
    }
}
