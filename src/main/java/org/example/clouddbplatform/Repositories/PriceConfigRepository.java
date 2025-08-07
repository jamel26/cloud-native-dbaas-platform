package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.PriceConfig;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface PriceConfigRepository extends JpaRepository<PriceConfig, Long> {
    // This method now correctly references the 'active' field we added to the entity.
    // The query finds the single active PriceConfig where the 'active' field is true.
    PriceConfig findByActiveTrue();

    // Alternatively, you could use a JPQL query for better clarity, if you prefer.
    @Query("SELECT p FROM PriceConfig p WHERE p.active = true")
    PriceConfig getActive();
}
