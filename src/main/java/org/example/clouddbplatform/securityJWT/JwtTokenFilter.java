package org.example.clouddbplatform.securityJWT;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.example.clouddbplatform.Repositories.UserRepository;
import org.example.clouddbplatform.entites.User;
import org.example.clouddbplatform.entites.UserRole;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;


import java.io.IOException;
import java.util.List;

@Component
public class JwtTokenFilter extends OncePerRequestFilter {
    private final JwtUtil jwtUtil;
    private final UserRepository userRepository;


    //    public JwtTokenFilter(JwtUtil jwtUtil) {
//        this.jwtUtil = jwtUtil;
//    }
    public JwtTokenFilter(JwtUtil jwtUtil, UserRepository userRepository) {
        this.jwtUtil = jwtUtil;
        this.userRepository = userRepository;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");

        // No token? Continue without setting auth
        if (header == null || !header.startsWith("Bearer ")) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = header.substring(7).trim();

        try {
            if (!jwtUtil.validateAccessToken(token)) {
                filterChain.doFilter(request, response);
                return;
            }

            String[] subject = jwtUtil.getSubject(token).split(",");
            Long userId = Long.parseLong(subject[0]);
            String email = subject[1];
            String role = jwtUtil.getRole(token);

//            User userDetails = User.builder()
//                    .id(userId)
//                    .email(email)
//                    .approved(true)
//                    .role(UserRole.valueOf(role))
//                    .build();
            User userDetails = userRepository.findById(userId)
                    .orElseThrow(() -> new RuntimeException("User not found"));

            if (!userDetails.isApproved()) {
                SecurityContextHolder.clearContext();
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                response.getWriter().write("Account not approved yet.");
                return;
            }

            UsernamePasswordAuthenticationToken authentication = new UsernamePasswordAuthenticationToken(
                    userDetails, null, List.of(new SimpleGrantedAuthority("ROLE_" + role)));

            authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
            SecurityContextHolder.getContext().setAuthentication(authentication);

        } catch (Exception ex) {
            // Do NOT throw or return unauthorized here — just continue without authentication
            SecurityContextHolder.clearContext(); // Optional: clean any partial auth
        }

        // Always proceed with the filter chain
        filterChain.doFilter(request, response);
    }
    //added lately



}