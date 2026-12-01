package com.parceltrack.user;

import com.parceltrack.audit.AuditEvent;
import com.parceltrack.audit.AuditService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder, AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Transactional
    public User registerSeller(String fullName, String email, String password) {
        validatePassword(password);
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException("An account with this email already exists.");
        }
        User seller = createUser(fullName, normalizedEmail, password, Role.SELLER, false);
        auditService.record(seller.getId(), AuditEvent.SELLER_REGISTERED,
                AuditService.TARGET_USER, seller.getId());
        return seller;
    }

    @Transactional
    public User createRider(String fullName, String email, String password) {
        return createRider(fullName, email, password, null);
    }

    @Transactional
    public User createRider(String fullName, String email, String password, String createdByEmail) {
        validatePassword(password);
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException("An account with this email already exists.");
        }
        User rider = createUser(fullName, normalizedEmail, password, Role.RIDER, true);
        if (createdByEmail != null) {
            User actor = getByEmail(createdByEmail);
            auditService.record(actor.getId(), AuditEvent.RIDER_CREATED,
                    AuditService.TARGET_USER, rider.getId());
        }
        return rider;
    }

    @Transactional
    public void changePassword(String email, String currentPassword, String newPassword) {
        validatePassword(newPassword);
        User user = getByEmail(email);
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("The current password is incorrect.");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
        auditService.record(user.getId(), AuditEvent.PASSWORD_CHANGED,
                AuditService.TARGET_USER, user.getId());
    }

    @Transactional
    public void setPassword(String email, String newPassword) {
        validatePassword(newPassword);
        User user = getByEmail(email);
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
    }

    public User getByEmail(String email) {
        return userRepository.findByEmailIgnoreCase(normalizeEmail(email))
                .orElseThrow(() -> new IllegalArgumentException("User not found."));
    }

    private User createUser(String fullName, String email, String password, Role role,
                            boolean mustChangePassword) {
        User user = new User();
        user.setFullName(fullName.trim());
        user.setEmail(email);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setRole(role);
        user.setEnabled(true);
        user.setMustChangePassword(mustChangePassword);
        return userRepository.save(user);
    }

    private String normalizeEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Email is required.");
        }
        return email.trim().toLowerCase();
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 10) {
            throw new IllegalArgumentException("Password must be at least 10 characters.");
        }
    }
}
