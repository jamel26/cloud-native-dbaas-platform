package org.example.clouddbplatform.entites;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
public class UsageRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private double cpuUsage;
    private int storageUsed;
    private LocalDateTime timestamp;

    @ManyToOne
    @JoinColumn(name = "dbinstance_id")
    private DBinstance database;
}
