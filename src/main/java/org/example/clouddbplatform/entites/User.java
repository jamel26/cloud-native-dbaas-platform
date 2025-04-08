package org.example.clouddbplatform.entites;

import jakarta.persistence.*;
import lombok.*;

import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Entity
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String username;
    private String password;

    @Enumerated(EnumType.STRING)
    private UserRole role;

    // One user can own many DB instances
    @OneToMany(mappedBy = "owner", cascade = CascadeType.ALL)
    private List<DBinstance> ownedDatabases;

    // Shared databases can be implemented later if needed
}
