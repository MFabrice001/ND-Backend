package com.portfolio.backend.services;

import com.portfolio.backend.models.ContactMessage;
import com.portfolio.backend.models.User;
import com.portfolio.backend.repositories.ContactMessageRepository;
import com.portfolio.backend.repositories.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class ContactMessageService {

    private final ContactMessageRepository repository;
    private final EmailService emailService;
    private final UserRepository userRepository;

    @Value("${admin.email:}")
    private String configuredAdminEmail;

    @Value("${ADMIN_DEFAULT_EMAIL:}")
    private String defaultAdminEmail;

    @Value("${ADMIN_USERNAME:admin}")
    private String adminUsername;

    @Autowired
    public ContactMessageService(ContactMessageRepository repository, EmailService emailService, UserRepository userRepository) {
        this.repository = repository;
        this.emailService = emailService;
        this.userRepository = userRepository;
    }

    public List<ContactMessage> getAllMessages() {
        return repository.findAllByOrderByCreatedAtDesc();
    }

    public Optional<ContactMessage> getMessageById(Long id) {
        return repository.findById(id);
    }

    private String resolveSystemAdminEmail() {
        String lookupUsername = (adminUsername != null && !adminUsername.isBlank()) ? adminUsername.trim() : "admin";
        Optional<User> adminUser = userRepository.findByUsername(lookupUsername);
        if (adminUser.isPresent() && adminUser.get().getEmail() != null && !adminUser.get().getEmail().isBlank()) {
            return adminUser.get().getEmail().trim();
        }

        // Fallback to any admin/user account with a configured email (matches OTP target)
        List<User> users = userRepository.findAll();
        for (User user : users) {
            if ("ROLE_ADMIN".equalsIgnoreCase(user.getRole()) && user.getEmail() != null && !user.getEmail().isBlank()) {
                return user.getEmail().trim();
            }
        }
        for (User user : users) {
            if (user.getEmail() != null && !user.getEmail().isBlank()) {
                return user.getEmail().trim();
            }
        }

        if (configuredAdminEmail != null && !configuredAdminEmail.isBlank()) {
            return configuredAdminEmail.trim();
        }
        if (defaultAdminEmail != null && !defaultAdminEmail.isBlank()) {
            return defaultAdminEmail.trim();
        }
        return null;
    }

    public ContactMessage createMessage(ContactMessage message) {
        if (message.getCreatedAt() == null) {
            message.setCreatedAt(LocalDateTime.now());
        }
        ContactMessage savedMessage = repository.save(message);

        String recipientEmail = resolveSystemAdminEmail();
        if (recipientEmail == null) {
            System.err.println(">>> [ContactMessageService] No admin/system email configured. Email notification for contact message #" + savedMessage.getId() + " was skipped.");
            return savedMessage;
        }

        String subjectLine = (message.getSubject() != null && !message.getSubject().isBlank())
                ? message.getSubject().trim()
                : "Website Inquiry";

        // Send email notification asynchronously to the same admin/system email used for OTP
        String emailBody = String.format(
            "You have received a new contact message on your website.\n\n" +
            "Name: %s %s\n" +
            "Email: %s\n" +
            "Phone: %s\n" +
            "Subject: %s\n\n" +
            "Message:\n%s\n\n" +
            "Log in to the Admin Dashboard to manage your messages.",
            message.getFirstName(),
            (message.getLastName() != null ? message.getLastName() : ""),
            message.getEmail(),
            (message.getNumber() != null && !message.getNumber().isBlank() ? message.getNumber() : "N/A"),
            subjectLine,
            message.getMessage()
        );
        emailService.sendEmailAsync(
                recipientEmail,
                "New Contact Message from " + message.getFirstName() + (message.getLastName() != null && !message.getLastName().isBlank() ? " " + message.getLastName() : "") + " - " + subjectLine,
                emailBody
        );

        return savedMessage;
    }

    public void deleteMessage(Long id) {
        repository.deleteById(id);
    }
}
