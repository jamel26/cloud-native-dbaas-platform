package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.User;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, Long> {
    User findByUsername(String username);
}
