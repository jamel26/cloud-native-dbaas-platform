package org.example.clouddbplatform.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.example.clouddbplatform.entites.UserRole;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class LoginResponse {
    private String email;
    private String accessToken;
    private Long id;
    private UserRole userRole;
    private String name;
    //todo add these
   // private String lastName;
    // private String phoneNumber;
}