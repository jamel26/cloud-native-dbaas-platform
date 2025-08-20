package org.example.clouddbplatform.securityJWT;

import org.example.clouddbplatform.Repositories.UserRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;

import java.util.List;

@Configuration
public class ApplicationSecurity {
    private final UserRepository userRepository;
    private final JwtTokenFilter jwtTokenFilter;

    public ApplicationSecurity(UserRepository userRepository, JwtTokenFilter jwtTokenFilter) {
        this.userRepository = userRepository;
        this.jwtTokenFilter = jwtTokenFilter;
    }

    @Bean
    public UserDetailsService userDetailsService() {
        return username -> userRepository.findByEmail(username)
                .orElseThrow(() -> new UsernameNotFoundException("User " + username + " not found"));
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration authConfig) throws Exception {
        return authConfig.getAuthenticationManager();
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .cors(cors -> cors.configurationSource(request -> {
                    CorsConfiguration config = new CorsConfiguration();
                    config.setAllowedOrigins(List.of("http://10.9.21.70:30100"));
                    config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
                    config.setAllowedHeaders(List.of("*"));
                    config.setAllowCredentials(true);
                    return config;
                }))
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/DataBase/auth/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/DataBase/auth/signup").permitAll()
                        .requestMatchers("/auth/**").permitAll()
                        .requestMatchers("/DataBase/api/usage-records/**").permitAll()
                        .requestMatchers("/DataBase/**").permitAll()
                        .requestMatchers("/DataBase/api/tag/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/DataBase/auth/login").permitAll()
                        .requestMatchers(HttpMethod.POST, "/DataBase/api/tag/createTag").permitAll()
                        .requestMatchers(HttpMethod.POST, "/DataBase/api/dbinstances/start/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/DataBase/api/dbinstances/stop/**").permitAll()
                        .requestMatchers("/DataBase/api/billing/**").permitAll()
                        .requestMatchers("/DataBase/api/invoices/**").permitAll()
                        .requestMatchers("/DataBase/api/plans/**").permitAll()
                        .requestMatchers("/error").permitAll()
                        .requestMatchers("/api/invoices/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/DataBase/api/plans/**").permitAll()








                        //.requestMatchers("/admin/**").hasRole("ADMIN")
                        .anyRequest().authenticated())
                .exceptionHandling(handler -> handler
                        .authenticationEntryPoint((request, response, ex) -> {
                            response.setStatus(401);
                            response.getWriter().write("Unauthorized: " + ex.getMessage());
                        }))
                .addFilterBefore(jwtTokenFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }
}