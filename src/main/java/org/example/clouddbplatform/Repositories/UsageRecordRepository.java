package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.UsageRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.data.domain.Page; // Ensure this import is correct
import org.springframework.data.domain.Pageable;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface UsageRecordRepository extends JpaRepository<UsageRecord, Long> {
    List<UsageRecord> findByDatabase_Name(String name);
    List<UsageRecord> findByDatabase_NameAndTimestampBetween(String name, LocalDateTime start, LocalDateTime end);
    Page<UsageRecord> findByDatabase_NameAndTimestampBetween(String instanceName, LocalDateTime start, LocalDateTime end, Pageable pageable);



}

