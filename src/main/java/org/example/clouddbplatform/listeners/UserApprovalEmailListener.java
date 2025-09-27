// src/main/java/org/example/clouddbplatform/listeners/UserApprovalEmailListener.java
package org.example.clouddbplatform.listeners;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.UserRepository;
import org.example.clouddbplatform.entites.User;
import org.example.clouddbplatform.events.UserApprovedEvent;
import org.example.clouddbplatform.services.EmailNotificationService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;

@Component
@RequiredArgsConstructor
public class UserApprovalEmailListener {

    private final UserRepository userRepository;
    private final EmailNotificationService email;

    @Value("${app.ui.base-url:http://localhost:3000}")
    private String uiBaseUrl;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onUserApproved(UserApprovedEvent evt) {
        User u = userRepository.findById(evt.getUserId()).orElse(null);
        if (u == null || u.getEmail() == null) return;

        String subject = "Your Cloud DB Platform account has been approved";
        String body = """
            <p>Hello %s,</p>
            <p>Your account has been <strong>approved</strong>. You can now sign in and start creating databases.</p>
            <p>
              <a href="%s" style="background:#2563eb;color:#fff;padding:10px 16px;border-radius:6px;
              text-decoration:none;display:inline-block">Open Console</a>
            </p>
            <p>If you weren’t expecting this email, you can ignore it.</p>
            <p>— Cloud DB Platform</p>
        """.formatted(escape(u.getName()), uiBaseUrl);

        try {
            email.sendSimpleEmail(u.getEmail(), subject, body);
        } catch (Exception ignore) {}
    }

    private static String escape(String s) {
        return (s == null || s.isBlank()) ? "there" : s.replace("<","&lt;").replace(">","&gt;");
    }
}
