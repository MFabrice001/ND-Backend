package com.portfolio.backend.controllers;

import com.portfolio.backend.models.User;
import com.portfolio.backend.payload.AuthRequests.*;
import com.portfolio.backend.payload.JwtResponse;
import com.portfolio.backend.repositories.UserRepository;
import com.portfolio.backend.security.JwtUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import com.portfolio.backend.services.EmailService;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private static final int MAX_OTP_ATTEMPTS = 5;
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    private final Map<Long, Integer> failedOtpAttempts = new ConcurrentHashMap<>();

    @Autowired
    AuthenticationManager authenticationManager;

    @Autowired
    UserRepository userRepository;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    JwtUtils jwtUtils;

    @Autowired
    JavaMailSender mailSender;

    @Autowired
    EmailService emailService;

    private String generateOtp() {
        int otp = 100000 + SECURE_RANDOM.nextInt(900000);
        return String.valueOf(otp);
    }

    private Optional<User> findUserByEmailOrUsername(String identifier) {
        if (identifier == null) return Optional.empty();
        String trimmed = identifier.trim();
        Optional<User> userOpt = userRepository.findByEmailIgnoreCase(trimmed);
        if (userOpt.isEmpty()) {
            userOpt = userRepository.findByUsername(trimmed);
        }
        return userOpt;
    }

    @PostMapping("/request-otp")
    public ResponseEntity<?> requestOtp(@Valid @RequestBody OtpRequest request) {
        Optional<User> userOpt = findUserByEmailOrUsername(request.getEmail());

        if (userOpt.isPresent()) {
            User user = userOpt.get();
            if (user.getEmail() == null || user.getEmail().isBlank()) {
                return ResponseEntity.badRequest().body("Admin email is not configured.");
            }

            String otp = generateOtp();
            user.setOtp(otp);
            user.setOtpExpiry(LocalDateTime.now().plusMinutes(5));
            userRepository.save(user);
            failedOtpAttempts.remove(user.getId());

            String emailBody = "Your OTP for Admin Login is: " + otp + "\n\nThis OTP will expire in 5 minutes.";
            boolean sent = emailService.sendOtpEmail(user.getEmail().trim(), "Admin Login OTP - NTD Build", emailBody);
            if (!sent) {
                Map<String, String> error = new HashMap<>();
                error.put("message", "Could not deliver OTP email. Verify your custom domain in Resend (RESEND_FROM_EMAIL) or set OTP_RESEND_API_KEY.");
                return ResponseEntity.status(502).body(error);
            }

            Map<String, String> response = new HashMap<>();
            response.put("message", "OTP sent successfully to admin email.");
            return ResponseEntity.ok(response);
        }
        return ResponseEntity.badRequest().body("User not found.");
    }

    @PostMapping("/verify-otp")
    public ResponseEntity<?> verifyOtp(@Valid @RequestBody VerifyOtpRequest request) {
        Optional<User> userOpt = findUserByEmailOrUsername(request.getEmail());

        if (userOpt.isPresent()) {
            User user = userOpt.get();
            if (user.getOtp() != null && user.getOtp().equals(request.getOtp()) && 
                user.getOtpExpiry() != null && user.getOtpExpiry().isAfter(LocalDateTime.now())) {
                
                failedOtpAttempts.remove(user.getId());

                if (user.getIsFirstLogin() != null && user.getIsFirstLogin()) {
                    Map<String, Object> response = new HashMap<>();
                    response.put("requiresPasswordReset", true);
                    return ResponseEntity.ok(response);
                }

                Authentication authentication = new UsernamePasswordAuthenticationToken(
                        user.getUsername(), null, org.springframework.security.core.authority.AuthorityUtils.createAuthorityList("ROLE_ADMIN"));
                SecurityContextHolder.getContext().setAuthentication(authentication);
                String jwt = jwtUtils.generateJwtToken(authentication);

                user.setOtp(null);
                user.setOtpExpiry(null);
                userRepository.save(user);

                return ResponseEntity.ok(new JwtResponse(jwt, user.getId(), user.getUsername(), "ROLE_ADMIN"));
            } else {
                int attempts = failedOtpAttempts.merge(user.getId(), 1, Integer::sum);
                if (attempts >= MAX_OTP_ATTEMPTS) {
                    user.setOtp(null);
                    user.setOtpExpiry(null);
                    userRepository.save(user);
                    failedOtpAttempts.remove(user.getId());
                    return ResponseEntity.status(429).body("Too many failed OTP attempts. Please request a new OTP.");
                }
                return ResponseEntity.badRequest().body("Invalid or expired OTP.");
            }
        }
        return ResponseEntity.badRequest().body("User not found.");
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@Valid @RequestBody ResetPasswordRequest request) {
        Optional<User> userOpt = findUserByEmailOrUsername(request.getEmail());

        if (userOpt.isPresent()) {
            User user = userOpt.get();
            if (user.getOtp() != null && user.getOtp().equals(request.getOtp()) && 
                user.getOtpExpiry() != null && user.getOtpExpiry().isAfter(LocalDateTime.now())) {
                
                failedOtpAttempts.remove(user.getId());
                user.setPassword(encoder.encode(request.getNewPassword()));
                user.setIsFirstLogin(false);
                user.setOtp(null);
                user.setOtpExpiry(null);
                userRepository.save(user);

                Authentication authentication = new UsernamePasswordAuthenticationToken(
                        user.getUsername(), null, org.springframework.security.core.authority.AuthorityUtils.createAuthorityList("ROLE_ADMIN"));
                SecurityContextHolder.getContext().setAuthentication(authentication);
                String jwt = jwtUtils.generateJwtToken(authentication);

                return ResponseEntity.ok(new JwtResponse(jwt, user.getId(), user.getUsername(), "ROLE_ADMIN"));
            }
            int attempts = failedOtpAttempts.merge(user.getId(), 1, Integer::sum);
            if (attempts >= MAX_OTP_ATTEMPTS) {
                user.setOtp(null);
                user.setOtpExpiry(null);
                userRepository.save(user);
                failedOtpAttempts.remove(user.getId());
                return ResponseEntity.status(429).body("Too many failed OTP attempts. Please request a new OTP.");
            }
            return ResponseEntity.badRequest().body("Invalid or expired OTP.");
        }
        return ResponseEntity.badRequest().body("User not found.");
    }
}
