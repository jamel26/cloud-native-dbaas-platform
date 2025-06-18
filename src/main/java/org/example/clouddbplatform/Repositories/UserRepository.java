package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.User;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByName(String name);
    Optional<User> findByEmail(String email);
    List<User> findByApprovedFalse();
    boolean existsByEmail(String email);

}
