package com.portfolio.backend.services;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.regex.Pattern;

@Service
public class EmailService {

    private static final Pattern SIMPLE_EMAIL_PATTERN = Pattern.compile("^[^\\s@\\r\\n]+@[^\\s@\\r\\n]+\\.[^\\s@\\r\\n]+$");

    @Value("${resend.api.key:}")
    private String resendApiKey;

    @Value("${resend.from.email:onboarding@resend.dev}")
    private String fromEmail;

    @Value("${otp.resend.api.key:}")
    private String otpResendApiKey;

    @Value("${otp.resend.from.email:onboarding@resend.dev}")
    private String otpFromEmail;

    @Value("${spring.mail.username:}")
    private String smtpUsername;

    @Value("${spring.mail.password:}")
    private String smtpPassword;

    @Autowired(required = false)
    private JavaMailSender mailSender;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    public CompletableFuture<Boolean> sendEmailAsync(String to, String subject, String body) {
        return sendEmailAsync(to, subject, body, null);
    }

    public CompletableFuture<Boolean> sendEmailAsync(String to, String subject, String body, String replyTo) {
        return CompletableFuture.supplyAsync(() -> sendEmail(to, subject, body, replyTo));
    }

    public boolean sendEmail(String to, String subject, String body) {
        return sendEmail(to, subject, body, null);
    }

    public boolean sendEmail(String to, String subject, String body, String replyTo) {
        if (sendViaResend(resendApiKey, fromEmail, to, subject, body, replyTo)) {
            return true;
        }
        return sendViaSmtp(to, subject, body, replyTo);
    }

    public boolean sendOtpEmail(String to, String subject, String body) {
        boolean hasVerifiedCustomDomain = fromEmail != null
                && !fromEmail.isBlank()
                && !"onboarding@resend.dev".equalsIgnoreCase(fromEmail.trim());

        if (hasVerifiedCustomDomain && sendViaResend(resendApiKey, fromEmail, to, subject, body, null)) {
            return true;
        }

        if (otpResendApiKey != null && !otpResendApiKey.isBlank()) {
            String sender = (otpFromEmail != null && !otpFromEmail.isBlank()) ? otpFromEmail : "onboarding@resend.dev";
            if (sendViaResend(otpResendApiKey, sender, to, subject, body, null)) {
                return true;
            }
        }

        if (sendViaResend(resendApiKey, fromEmail, to, subject, body, null)) {
            return true;
        }

        return sendViaSmtp(to, subject, body, null);
    }

    private boolean sendViaResend(String apiKey, String senderEmail, String to, String subject, String body, String replyTo) {
        if (apiKey == null || apiKey.trim().isEmpty()) {
            return false;
        }

        try {
            String effectiveSender = (senderEmail != null && !senderEmail.isBlank()) ? senderEmail.trim() : "onboarding@resend.dev";
            String validReplyTo = sanitizeEmail(replyTo);

            StringBuilder payloadBuilder = new StringBuilder();
            payloadBuilder.append("{")
                    .append("\"from\":\"NTD Build <").append(escapeJson(effectiveSender)).append(">\",")
                    .append("\"to\":[\"").append(escapeJson(to)).append("\"],")
                    .append("\"subject\":\"").append(escapeJson(subject)).append("\",")
                    .append("\"text\":\"").append(escapeJson(body)).append("\"");
            if (validReplyTo != null) {
                payloadBuilder.append(",\"reply_to\":\"").append(escapeJson(validReplyTo)).append("\"");
            }
            payloadBuilder.append("}");

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create("https://api.resend.com/emails"))
                    .header("Authorization", "Bearer " + apiKey.trim())
                    .header("Content-Type", "application/json")
                    .timeout(Duration.ofSeconds(10))
                    .POST(HttpRequest.BodyPublishers.ofString(payloadBuilder.toString()))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() >= 200 && response.statusCode() < 300) {
                System.out.println(">>> [EmailService] Email sent successfully to " + to + " via Resend API: " + response.body());
                return true;
            } else {
                System.err.println(">>> [EmailService] Resend API error (status " + response.statusCode() + ") for " + to + ": " + response.body());
                return false;
            }
        } catch (Exception e) {
            System.err.println(">>> [EmailService] Exception while sending email via Resend to " + to + ": " + e.getMessage());
            return false;
        }
    }

    private boolean sendViaSmtp(String to, String subject, String body, String replyTo) {
        if (mailSender != null && smtpUsername != null && !smtpUsername.isBlank()
                && smtpPassword != null && !smtpPassword.isBlank()) {
            try {
                SimpleMailMessage mailMessage = new SimpleMailMessage();
                mailMessage.setFrom(smtpUsername.trim());
                mailMessage.setTo(to);
                mailMessage.setSubject(subject);
                mailMessage.setText(body);
                String validReplyTo = sanitizeEmail(replyTo);
                if (validReplyTo != null) {
                    mailMessage.setReplyTo(validReplyTo);
                }
                mailSender.send(mailMessage);
                System.out.println(">>> [EmailService] Email sent successfully to " + to + " via SMTP.");
                return true;
            } catch (Exception e) {
                System.err.println(">>> [EmailService] SMTP fallback failed for " + to + ": " + e.getMessage());
            }
        }
        return false;
    }

    private String sanitizeEmail(String email) {
        if (email == null) return null;
        String trimmed = email.trim();
        if (SIMPLE_EMAIL_PATTERN.matcher(trimmed).matches()) {
            return trimmed;
        }
        return null;
    }

    private String escapeJson(String input) {
        if (input == null) return "";
        return input.replace("\\", "\\\\")
                    .replace("\"", "\\\"")
                    .replace("\b", "\\b")
                    .replace("\f", "\\f")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r")
                    .replace("\t", "\\t");
    }
}

