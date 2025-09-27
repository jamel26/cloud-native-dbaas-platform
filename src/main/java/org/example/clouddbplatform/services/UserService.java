// src/main/java/org/example/clouddbplatform/services/UserService.java
package org.example.clouddbplatform.services;

import jakarta.transaction.Transactional;
import org.example.clouddbplatform.Repositories.UserRepository;
import org.example.clouddbplatform.dto.SignupRequest;
import org.example.clouddbplatform.dto.UserResponse;
import org.example.clouddbplatform.entites.User;
import org.example.clouddbplatform.entites.UserRole;
import org.example.clouddbplatform.events.UserApprovedEvent;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.stream.Collectors;

@Service
@Transactional
public class UserService implements IUserService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private ApplicationEventPublisher events;

    @Override
    public List<UserResponse> getPendingUsers() {
        return userRepository.findByApprovedFalse()
                .stream()
                .map(user -> {
                    UserResponse r = new UserResponse();
                    r.setId(user.getId());
                    r.setName(user.getName());
                    r.setEmail(user.getEmail());
                    r.setRole(user.getRole());
                    r.setApproved(user.isApproved());
                    r.setOrganizationName(user.getOrganizationName());
                    r.setPhoneNumber(user.getPhoneNumber());
                    return r;
                }).collect(Collectors.toList());
    }

    @Override
    public void approveUser(Long id) {
        User user = userRepository.findById(id).orElseThrow();
        user.setApproved(true);
        userRepository.save(user);

        // ✅ pass "this" as source + userId
        events.publishEvent(new UserApprovedEvent(this, user.getId()));
    }

    @Override
    public void rejectUser(Long id) {
        userRepository.deleteById(id);
    }

    @Override
    public User findByEmail(String email) {
        return userRepository.findByEmail(email)
                .orElseThrow(() -> new RuntimeException("User not found"));
    }

    @Override
    public User signup(SignupRequest signupRequest) {
        if (userRepository.existsByEmail(signupRequest.getEmail())) {
            throw new IllegalStateException("Email already in use");
        }

        User user = User.builder()
                .email(signupRequest.getEmail())
                .name(signupRequest.getName())
                .phoneNumber(signupRequest.getPhoneNumber())
                .password(passwordEncoder.encode(signupRequest.getPassword()))
                .approved(false) // requires admin approval
                .role(UserRole.valueOf(signupRequest.getRole()))
                .organizationName(signupRequest.getOrganizationName())
                .build();

        return userRepository.save(user);
    }

    @Override
    public List<UserResponse> getAllUsers() {
        return userRepository.findAll()
                .stream()
                .map(user -> {
                    UserResponse r = new UserResponse();
                    r.setId(user.getId());
                    r.setName(user.getName());
                    r.setEmail(user.getEmail());
                    r.setRole(user.getRole());
                    r.setApproved(user.isApproved());
                    r.setOrganizationName(user.getOrganizationName());
                    r.setPhoneNumber(user.getPhoneNumber());
                    return r;
                }).collect(Collectors.toList());
    }
}
