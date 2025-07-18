package org.example.clouddbplatform.controllers;

import lombok.RequiredArgsConstructor;
import org.example.clouddbplatform.dto.UserResponse;
import org.example.clouddbplatform.securityJWT.JwtUtil;
import org.example.clouddbplatform.services.IUserService;
import org.example.clouddbplatform.services.UserService;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/auth/api/admin")
@RequiredArgsConstructor
@CrossOrigin(origins={"http://localhost:4200",
        "http://192.168.204.153:30100","http://10.9.21.70:30100"})
public class AdminController {
    private final JwtUtil jwtUtil;
    private final IUserService userService;

    @GetMapping("/pending")
    //@PreAuthorize("hasRole('ADMIN')")
    public List<UserResponse> getPendingUsers() {
        return userService.getPendingUsers();
    }

    @PostMapping("/approve/{id}")
    //@PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> approveUser(@PathVariable Long id) {
        userService.approveUser(id);
        return ResponseEntity.ok("User approved");
    }

    @DeleteMapping("/reject/{id}")
    //@PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<?> rejectUser(@PathVariable Long id) {
        userService.rejectUser(id);
        return ResponseEntity.ok("User rejected");
    }
    @GetMapping("/all")
    //@PreAuthorize("hasRole('ADMIN')")
    public List<UserResponse> getAllUsers() {
        return userService.getAllUsers();
    }

}
