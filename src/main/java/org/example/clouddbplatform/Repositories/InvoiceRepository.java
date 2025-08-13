package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.Invoice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {
    List<Invoice> findByUserId(Long userId);

    List<Invoice> findByInstance_IdDBinstance(Integer idDBinstance);

    List<Invoice> findByPeriodStartBetween(LocalDateTime start, LocalDateTime end);
    // InvoiceRepository.java
    List<Invoice> findByInstance_IdDBinstance(Long id);

    // in InvoiceRepository
    @Query("""
  select i from Invoice i
  join fetch i.user u
  join fetch i.instance inst
  where u.id = :userId
  order by i.createdAt desc
""")
    List<Invoice> findAllForUserWithJoins(@Param("userId") Long userId);


}
