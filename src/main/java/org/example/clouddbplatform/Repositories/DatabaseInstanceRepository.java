package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.DBinstance;
import org.example.clouddbplatform.entites.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface DatabaseInstanceRepository extends JpaRepository<DBinstance, Long> {
    Optional<DBinstance> findByName(String name);

    // Ownership checks
    Optional<DBinstance> findByIdDBinstanceAndOwnerEmail(Long id, String email);

    // Efficient list by owner (excluding soft-deleted)
    List<DBinstance> findByOwnerEmailAndDeletedAtIsNull(String email);

}
