package com.portfolio.backend.services;

import com.portfolio.backend.models.ContactMessage;
import com.portfolio.backend.repositories.ContactMessageRepository;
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

    @Value("${contact.recipient.email:ntdbuilddesignsolution@gmail.com}")
    private String contactRecipientEmail;

    @Autowired
    public ContactMessageService(ContactMessageRepository repository, EmailService emailService) {
        this.repository = repository;
        this.emailService = emailService;
    }

    public List<ContactMessage> getAllMessages() {
        return repository.findAllByOrderByCreatedAtDesc();
    }

    public Optional<ContactMessage> getMessageById(Long id) {
        return repository.findById(id);
    }

    public ContactMessage createMessage(ContactMessage message) {
        if (message.getCreatedAt() == null) {
            message.setCreatedAt(LocalDateTime.now());
        }
        ContactMessage savedMessage = repository.save(message);

        String recipientEmail = (contactRecipientEmail != null && !contactRecipientEmail.isBlank())
                ? contactRecipientEmail.trim()
                : "ntdbuilddesignsolution@gmail.com";

        String subjectLine = (message.getSubject() != null && !message.getSubject().isBlank())
                ? message.getSubject().trim()
                : "Website Inquiry";

        // Send email notification asynchronously to the Contact Us email with Reply-To set to sender
        String emailBody = String.format(
            "You have received a new contact message on your website.\n\n" +
            "Name: %s %s\n" +
            "Email: %s\n" +
            "Phone: %s\n" +
            "Subject: %s\n\n" +
            "Message:\n%s\n\n" +
            "Reply directly to this email to respond to %s, or log in to the Admin Dashboard to manage your messages.",
            message.getFirstName(),
            (message.getLastName() != null ? message.getLastName() : ""),
            message.getEmail(),
            (message.getNumber() != null && !message.getNumber().isBlank() ? message.getNumber() : "N/A"),
            subjectLine,
            message.getMessage(),
            message.getEmail()
        );
        emailService.sendEmailAsync(
                recipientEmail,
                "New Contact Message from " + message.getFirstName() + (message.getLastName() != null && !message.getLastName().isBlank() ? " " + message.getLastName() : "") + " - " + subjectLine,
                emailBody,
                message.getEmail()
        );

        return savedMessage;
    }

    public void deleteMessage(Long id) {
        repository.deleteById(id);
    }
}
