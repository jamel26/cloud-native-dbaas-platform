package org.example.clouddbplatform.services;


import com.itextpdf.kernel.pdf.*;
import com.itextpdf.layout.*;
import com.itextpdf.layout.element.*;
import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.entites.Invoice;
import org.example.clouddbplatform.entites.InvoiceLine;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.time.format.DateTimeFormatter;

@Service
@RequiredArgsConstructor
public class PdfGeneratorService {

    public byte[] generatePdfForInvoice(Invoice invoice) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        PdfWriter writer = new PdfWriter(out);
        PdfDocument pdf = new PdfDocument(writer);
        Document document = new Document(pdf);

        document.add(new Paragraph("🧾 FACTURE").setBold().setFontSize(20));
        document.add(new Paragraph("ID: " + invoice.getId()));
        document.add(new Paragraph("Période: " + invoice.getPeriodStart().format(DateTimeFormatter.ISO_LOCAL_DATE) +
                " → " + invoice.getPeriodEnd().format(DateTimeFormatter.ISO_LOCAL_DATE)));
        document.add(new Paragraph("Total: " + invoice.getTotal() + " " + invoice.getCurrency()));
        document.add(new Paragraph("Statut: " + invoice.getStatus()));

        document.add(new Paragraph("---- Détails ----").setBold());

        for (InvoiceLine line : invoice.getLines()) {
            document.add(new Paragraph("Type: " + line.getType() +
                    " | Qté: " + line.getQuantity() +
                    " | Prix unitaire: " + line.getUnitPrice() +
                    " | Montant: " + line.getAmount()));
        }

        document.close();
        return out.toByteArray();
    }
}
