// src/main/java/org/example/clouddbplatform/listeners/InvoiceEmailListener.java
package org.example.clouddbplatform.listeners;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.Repositories.InvoiceRepository;
import org.example.clouddbplatform.entites.Invoice;
import org.example.clouddbplatform.events.InvoiceCreatedEvent;
import org.example.clouddbplatform.services.PdfGeneratorService;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.event.TransactionPhase;

import jakarta.mail.internet.MimeMessage;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;

@Component
@RequiredArgsConstructor
public class InvoiceEmailListener {

    private final InvoiceRepository invoiceRepository;
    private final PdfGeneratorService pdfGeneratorService;
    private final JavaMailSender mailSender;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onInvoiceCreated(InvoiceCreatedEvent event) {
        Invoice invoice = invoiceRepository.findById(event.invoiceId())
                .orElse(null);
        if (invoice == null || invoice.getUser() == null || invoice.getUser().getEmail() == null) return;

        try {
            byte[] pdf = pdfGeneratorService.generatePdfForInvoice(invoice);

            MimeMessage msg = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(msg, true, StandardCharsets.UTF_8.name());

            helper.setTo(invoice.getUser().getEmail());
            helper.setSubject("Your invoice #" + invoice.getId());
            helper.setText(buildBody(invoice), false);

            helper.addAttachment("invoice-" + invoice.getId() + ".pdf", new ByteArrayResource(pdf));
            mailSender.send(msg);
        } catch (Exception e) {
            // log and swallow — you can add retry/queue later
            // LoggerFactory.getLogger(getClass()).error("Failed to email invoice {}", event.invoiceId(), e);
        }
    }

    private String buildBody(Invoice invoice) {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd");
        String period = invoice.getPeriodStart().format(fmt) + " → " + invoice.getPeriodEnd().format(fmt);
        return """
                Hello,

                A new invoice is available.

                Invoice #: %s
                Period   : %s
                Total    : %.2f %s
                Status   : %s

                The PDF is attached.

                Thanks!
                """.formatted(
                invoice.getId(),
                period,
                invoice.getTotal(),
                invoice.getCurrency() != null ? invoice.getCurrency() : "TND",
                invoice.getStatus()
        );
    }
}
