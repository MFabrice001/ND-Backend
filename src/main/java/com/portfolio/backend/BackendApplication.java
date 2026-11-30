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

            // Try to find existing admin by username
            java.util.Optional<User> existingByUsername = userRepository.findByUsername(adminUsername != null ? adminUsername : "admin");
            java.util.Optional<User> existingByEmail = userRepository.findByEmail(adminEmail);

            if (existingByUsername.isPresent()) {
                // Admin user already exists - update email if needed
                User admin = existingByUsername.get();
                if (adminEmail != null && !adminEmail.equals(admin.getEmail())) {
                    admin.setEmail(adminEmail);
                    userRepository.save(admin);
                    System.out.println("Updated admin email to: " + admin.getEmail());
                } else {
                    System.out.println("Admin user already configured correctly.");
                }
            } else if (existingByEmail.isEmpty()) {
                // No admin exists at all – create one only if credentials are supplied
                if (adminUsername == null || adminPassword == null || adminEmail == null) {
                    System.err.println(">>> [Security] ADMIN_USERNAME, ADMIN_PASSWORD, and ADMIN_EMAIL must be set to auto‑create an admin account. Skipping admin creation.");
                } else {
                    User admin = new User();
                    admin.setUsername(adminUsername);
                    admin.setEmail(adminEmail);
                    admin.setFullName("System Administrator");
                    admin.setPassword(passwordEncoder.encode(adminPassword));
                    admin.setIsFirstLogin(true);
                    userRepository.save(admin);
                    System.out.println("Admin user created with username: " + adminUsername);
                }
            }
        };
    }
}
