package com.portfolio.backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.security.crypto.password.PasswordEncoder;
import com.portfolio.backend.models.User;
import com.portfolio.backend.repositories.UserRepository;

@SpringBootApplication
public class BackendApplication {

	public static void main(String[] args) {
		SpringApplication.run(BackendApplication.class, args);
	}

    @Bean
    CommandLineRunner initDatabase(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        return args -> {
            // Load admin credentials from environment (required for production)
            String adminUsername = System.getenv("ADMIN_USERNAME");
            String adminPassword = System.getenv("ADMIN_PASSWORD");
            String adminEmail = System.getenv("ADMIN_EMAIL");

            String effectiveUsername = (adminUsername != null && !adminUsername.isBlank()) ? adminUsername.trim() : "admin";
            String effectiveEmail = (adminEmail != null && !adminEmail.isBlank()) ? adminEmail.trim() : null;

            // Try to find existing admin by username
            java.util.Optional<User> existingByUsername = userRepository.findByUsername(effectiveUsername);
            java.util.Optional<User> existingByEmail = (effectiveEmail != null)
                    ? userRepository.findByEmail(effectiveEmail)
                    : java.util.Optional.empty();

            if (existingByUsername.isPresent()) {
                // Admin user already exists - only populate email if currently blank so Settings changes persist
                User admin = existingByUsername.get();
                if ((admin.getEmail() == null || admin.getEmail().isBlank()) && effectiveEmail != null) {
                    admin.setEmail(effectiveEmail);
                    userRepository.save(admin);
                    System.out.println("Initialized admin email to: " + admin.getEmail());
                } else {
                    System.out.println("Admin user already configured correctly.");
                }
            } else if (existingByEmail.isEmpty()) {
                // No admin exists at all – create one only if credentials are supplied
                if (adminUsername == null || adminUsername.isBlank()
                        || adminPassword == null || adminPassword.isBlank()
                        || effectiveEmail == null) {
                    System.err.println(">>> [Security] ADMIN_USERNAME, ADMIN_PASSWORD, and ADMIN_EMAIL must be set to auto‑create an admin account. Skipping admin creation.");
                } else {
                    User admin = new User();
                    admin.setUsername(effectiveUsername);
                    admin.setEmail(effectiveEmail);
                    admin.setRole("ROLE_ADMIN");
                    admin.setFullName("System Administrator");
                    admin.setPassword(passwordEncoder.encode(adminPassword));
                    admin.setIsFirstLogin(true);
                    userRepository.save(admin);
                    System.out.println("Admin user created with username: " + effectiveUsername);
                }
            }
        };
    }
}
