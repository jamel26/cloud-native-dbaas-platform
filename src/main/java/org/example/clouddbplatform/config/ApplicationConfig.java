package org.example.clouddbplatform.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.hibernate5.Hibernate5Module;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.example.clouddbplatform.Repositories.UserRepository;
import org.example.clouddbplatform.entites.User;
import org.example.clouddbplatform.entites.UserRole;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.client.RestTemplate;

@Configuration
@EnableScheduling
public class ApplicationConfig {

    @Bean
    public RestTemplate restTemplate() {
        return new RestTemplate();
    }

    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();
        mapper.registerModule(new JavaTimeModule());
        return mapper;
    }
    @Bean
    CommandLineRunner init(UserRepository userRepo, PasswordEncoder encoder) {
        return args -> {
            if (userRepo.findByEmail("admin@nextstep.com").isEmpty()) {
                User admin = new User();
                admin.setEmail("admin@nextstep.com");
                admin.setPassword(encoder.encode("admin123"));
                admin.setRole(UserRole.ADMIN);
                admin.setApproved(true);
                userRepo.save(admin);
            }
        };
    }
    public class JacksonHibernateConfig {
        @Bean
        public Hibernate5Module hibernateModule() {
            Hibernate5Module m = new Hibernate5Module();
            m.enable(Hibernate5Module.Feature.SERIALIZE_IDENTIFIER_FOR_LAZY_NOT_LOADED_OBJECTS);
            return m; // do NOT enable FORCE_LAZY_LOADING in APIs
        }

    }
}