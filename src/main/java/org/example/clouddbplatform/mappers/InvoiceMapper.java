// src/main/java/org/example/clouddbplatform/mappers/InvoiceMapper.java
package org.example.clouddbplatform.mappers;

import org.example.clouddbplatform.dto.InvoiceDTO;
import org.example.clouddbplatform.dto.InvoiceLineDTO;
import org.example.clouddbplatform.dto.InvoiceSimpleDTO;
import org.example.clouddbplatform.entites.Invoice;

import java.util.List;

public final class InvoiceMapper {

    private InvoiceMapper() {}

    /** Minimal DTO for Angular tables (includes instanceId). */
    public static InvoiceSimpleDTO toSimple(Invoice i) {
        InvoiceSimpleDTO dto = new InvoiceSimpleDTO();
        dto.setId(i.getId());
        dto.setUserId(i.getUser() != null ? i.getUser().getId() : null);
        dto.setInstanceId(
                (i.getInstance() != null && i.getInstance().getIdDBinstance() != null)
                        ? Long.valueOf(i.getInstance().getIdDBinstance().longValue())
                        : null
        );

        dto.setBillingModeSnapshot(i.getBillingModeSnapshot() != null ? i.getBillingModeSnapshot().name() : null);
        dto.setTotal(i.getTotal());
        dto.setCurrency(i.getCurrency());
        dto.setStatus(i.getStatus() != null ? i.getStatus().name() : null);
        dto.setPeriodStart(i.getPeriodStart());
        dto.setPeriodEnd(i.getPeriodEnd());
        dto.setDueDate(i.getDueDate());
        dto.setCreatedAt(i.getCreatedAt());
        return dto;
    }

    /** Rich DTO (email, instance name, etc.). */
    public static InvoiceDTO toDto(Invoice i) {
        InvoiceDTO dto = new InvoiceDTO();
        dto.setId(i.getId());
        dto.setNumber(i.getNumber());
        dto.setUserEmail(i.getUser() != null ? i.getUser().getEmail() : null);
        dto.setInstanceName(i.getInstance() != null ? i.getInstance().getName() : null);
        dto.setPeriodStart(i.getPeriodStart());
        dto.setPeriodEnd(i.getPeriodEnd());
        dto.setBillingMode(i.getBillingModeSnapshot() != null ? i.getBillingModeSnapshot().name() : null);
        dto.setTotal(i.getTotal());
        dto.setCurrency(i.getCurrency());
        dto.setStatus(i.getStatus() != null ? i.getStatus().name() : null);
        dto.setCreatedAt(i.getCreatedAt());
        dto.setDueDate(i.getDueDate());
        dto.setPaidAt(i.getPaidAt());

        // If you later need lines and you fetch them eagerly, uncomment:
        // if (i.getLines() != null) {
        //     List<InvoiceLineDTO> lines = i.getLines().stream().map(l -> {
        //         InvoiceLineDTO ld = new InvoiceLineDTO();
        //         ld.setType(l.getType() != null ? l.getType().name() : null);
        //         ld.setQuantity(l.getQuantity());
        //         ld.setUnitPrice(l.getUnitPrice());
        //         ld.setAmount(l.getAmount());
        //         return ld;
        //     }).toList();
        //     dto.setLines(lines);
        // }

        return dto;
    }
}
