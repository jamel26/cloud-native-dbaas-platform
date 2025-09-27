package org.example.clouddbplatform.services;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;

@Service
public class EmailNotificationService {

    private final JavaMailSender mailSender;

    @Value("${app.mail.from}")
    private String from;

    @Value("${app.mail.fromName:Cloud DB Platform}")
    private String fromName;

    public EmailNotificationService(JavaMailSender mailSender) {
        this.mailSender = mailSender;
    }

    public void sendInvoiceEmail(String toEmail, String subject, String htmlBody,
                                 byte[] pdfBytes, String pdfName) throws MessagingException {

        MimeMessage message = mailSender.createMimeMessage();
        MimeMessageHelper helper =
                new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());

        // ⬇️ Put it here
        try {
            helper.setFrom(new InternetAddress(from, fromName));
        } catch (UnsupportedEncodingException e) {
            throw new RuntimeException(e);
        }

        helper.setTo(toEmail);
        helper.setSubject(subject);
        helper.setText(htmlBody, true);
        if (pdfBytes != null) {
            helper.addAttachment(pdfName, new ByteArrayResource(pdfBytes));
        }
        mailSender.send(message);
    }
    // in EmailNotificationService
    public void sendSimpleEmail(String to, String subject, String htmlBody) throws MessagingException {
        sendInvoiceEmail(to, subject, htmlBody, null, null);
    }

}
