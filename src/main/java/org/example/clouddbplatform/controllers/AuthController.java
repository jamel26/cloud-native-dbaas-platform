package org.example.clouddbplatform.controllers;
import jakarta.validation.Valid;
import org.example.clouddbplatform.dto.AuthRequest;
import org.example.clouddbplatform.dto.AuthResponse;
import org.example.clouddbplatform.dto.LoginResponse;
import org.example.clouddbplatform.dto.SignupRequest;
import org.example.clouddbplatform.entites.User;
import org.example.clouddbplatform.securityJWT.JwtUtil;
import org.example.clouddbplatform.services.IUserService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/auth")
@CrossOrigin(origins={"http://localhost:4200",
        "http://192.168.204.153:30100","http://10.9.21.70:30100"})
public class AuthController {

    private final AuthenticationManager authenticationManager;
    private final JwtUtil jwtUtil;
    private final IUserService userService;

    public AuthController(AuthenticationManager authenticationManager, JwtUtil jwtUtil, IUserService userService) {
        this.authenticationManager = authenticationManager;
        this.jwtUtil = jwtUtil;
        this.userService = userService;
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody @Valid AuthRequest request) {
        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getEmail(), request.getPassword()));
            User user = userService.findByEmail(request.getEmail());
            String accessToken = jwtUtil.generateAccessToken(user);
            AuthResponse response = new AuthResponse(
                    accessToken
            );
            return ResponseEntity.ok(response);
        } catch (Exception ex) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body("Invalid credentials");
        }
    }

    @PostMapping("/signup")
    public ResponseEntity<?> signup(@RequestBody @Valid SignupRequest request) {
        try {
            User user = userService.signup(request);
            String accessToken = jwtUtil.generateAccessToken(user);
            LoginResponse response = new LoginResponse(
                    user.getEmail(),
                    accessToken,
                    user.getId(),
                    user.getRole(),
                    user.getName());
//                    user.getLastName(),
                   // user.getPhoneNumber());
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
        } catch (IllegalStateException ex) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(ex.getMessage());
        }
    }
}