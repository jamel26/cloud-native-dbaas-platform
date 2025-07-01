package org.example.clouddbplatform.services;

import org.example.clouddbplatform.dto.SignupRequest;
import org.example.clouddbplatform.dto.UserResponse;
import org.example.clouddbplatform.entites.User;

import java.util.List;

public interface IUserService {
    List<UserResponse> getPendingUsers();
    void approveUser(Long id);
    void rejectUser(Long id);
    User findByEmail(String email);
    User signup(SignupRequest signupRequest);
    List<UserResponse> getAllUsers();
}
