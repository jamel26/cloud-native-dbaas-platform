package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.UsageRecord;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UsageRecordRepository extends JpaRepository<UsageRecord, Long> {

}

