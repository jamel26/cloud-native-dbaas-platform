package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.DBinstance;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DatabaseInstanceRepository extends JpaRepository<DBinstance, Long> {
}
