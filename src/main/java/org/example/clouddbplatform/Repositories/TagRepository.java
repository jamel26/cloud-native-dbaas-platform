package org.example.clouddbplatform.Repositories;

import org.example.clouddbplatform.entites.Tag;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface TagRepository extends JpaRepository<Tag, Long> {
    Tag findByKeyAndValue(String key, String value);
}

