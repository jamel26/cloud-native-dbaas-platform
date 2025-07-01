package org.example.clouddbplatform.services;

import jakarta.transaction.Transactional;
import org.example.clouddbplatform.Repositories.UserRepository;
import org.example.clouddbplatform.dto.SignupRequest;
import org.example.clouddbplatform.dto.UserResponse;
import org.example.clouddbplatform.entites.User;
import org.example.clouddbplatform.entites.UserRole;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.stream.Collectors;



@Service
@Transactional
public class UserService implements IUserService {
   @Autowired
    private  UserRepository userRepository;

    @Autowired
    private  PasswordEncoder passwordEncoder;



    @Override
    public List<UserResponse> getPendingUsers() {
        return userRepository.findByApprovedFalse().stream().map(user -> {
            UserResponse response = new UserResponse();
            response.setId(user.getId());
            response.setName(user.getName());
            response.setEmail(user.getEmail());
            response.setRole(user.getRole());
            response.setApproved(user.isApproved());
            response.setOrganizationName(user.getOrganizationName());
            response.setPhoneNumber(user.getPhoneNumber());
            return response;
        }).collect(Collectors.toList());
    }

    @Override
    public void approveUser(Long id) {
        User user = userRepository.findById(id).orElseThrow();
        user.setApproved(true);
        userRepository.save(user);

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
               //.lastName(signupRequest.getLastName())
                .phoneNumber(signupRequest.getPhoneNumber())
                .password(passwordEncoder.encode(signupRequest.getPassword()))
                .approved(false)
                .role(UserRole.CLIENT)
                .role(UserRole.valueOf(signupRequest.getRole()))
                .organizationName(signupRequest.getOrganizationName())
                .build();

        return userRepository.save(user);
    }

    @Override
    public List<UserResponse> getAllUsers() {
        return userRepository.findAll().stream().map(user -> {
            UserResponse response = new UserResponse();
            response.setId(user.getId());
            response.setName(user.getName());
            response.setEmail(user.getEmail());
            response.setRole(user.getRole());
            response.setApproved(user.isApproved());
            return response;
        }).collect(Collectors.toList());
    }


}
