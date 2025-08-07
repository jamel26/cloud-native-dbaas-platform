package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {
    List<Invoice> findByUserId(Long userId);

    // CORRECTED: The method name now correctly refers to the 'idDBinstance'
    // field of the 'DBinstance' entity, which is accessed via the 'instance'
    // property of the Invoice. The underscore '_' is used to traverse the
    // object graph.
    List<Invoice> findByInstance_IdDBinstance(Integer idDBinstance);

    List<Invoice> findByPeriodStartBetween(LocalDateTime start, LocalDateTime end);
}
