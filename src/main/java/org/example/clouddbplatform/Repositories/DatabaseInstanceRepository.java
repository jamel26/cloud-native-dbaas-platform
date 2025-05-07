package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.DBinstance;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface DatabaseInstanceRepository extends JpaRepository<DBinstance, Long> {
    Optional<DBinstance> findByName(String name);
}
