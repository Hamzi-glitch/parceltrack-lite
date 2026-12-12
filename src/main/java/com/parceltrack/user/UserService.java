package com.parceltrack.user;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private static final String EMAIL_ALREADY_EXISTS = "An account with this email already exists.";

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public User registerSeller(String fullName, String email, String password) {
        validatePassword(password);
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException(EMAIL_ALREADY_EXISTS);
        }
        return createUser(fullName, normalizedEmail, password, Role.SELLER, false);
    }

    @Transactional
    public User createRider(String createdByEmail, String fullName, String email, String password) {
        requireAdmin(createdByEmail);
        validatePassword(password);
        String normalizedEmail = normalizeEmail(email);
        if (userRepository.existsByEmailIgnoreCase(normalizedEmail)) {
            throw new IllegalArgumentException(EMAIL_ALREADY_EXISTS);
        }
        return createUser(fullName, normalizedEmail, password, Role.RIDER, true);
    }

    @Transactional
    public void changePassword(String email, String currentPassword, String newPassword) {
        validatePassword(newPassword);
        User user = getByEmail(email);
        if (!passwordEncoder.matches(currentPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("The current password is incorrect.");
        }
        if (passwordEncoder.matches(newPassword, user.getPasswordHash())) {
            throw new IllegalArgumentException("The new password must be different from the current password.");
        }
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        user.setMustChangePassword(false);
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
        try {
            return userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException exception) {
            throw new IllegalArgumentException(EMAIL_ALREADY_EXISTS, exception);
        }
    }

    private void requireAdmin(String email) {
        if (email == null || email.isBlank()) {
            throw new AccessDeniedException("Not authenticated");
        }
        User actor = userRepository.findByEmailIgnoreCase(email.trim())
                .orElseThrow(() -> new AccessDeniedException("Unknown user"));
        if (!actor.isEnabled() || actor.getRole() != Role.ADMIN) {
            throw new AccessDeniedException("Role not permitted");
        }
    }

    private String normalizeEmail(String email) {
        if (email == null || email.trim().isEmpty()) {
            throw new IllegalArgumentException("Email is required.");
        }
        return email.trim().toLowerCase();
    }

    private void validatePassword(String password) {
        if (password == null || password.length() < 10 || password.length() > 100) {
            throw new IllegalArgumentException("Password must be 10 to 100 characters.");
        }
        boolean hasUppercase = password.chars().anyMatch(Character::isUpperCase);
        boolean hasLowercase = password.chars().anyMatch(Character::isLowerCase);
        boolean hasDigit = password.chars().anyMatch(Character::isDigit);
        boolean hasSpecial = password.chars().anyMatch(character ->
                "!@#$%^&*()-_=+[]{};:'\",.<>/?\\|`~".indexOf(character) >= 0);
        if (!hasUppercase || !hasLowercase || !hasDigit || !hasSpecial) {
            throw new IllegalArgumentException(
                    "Password must include uppercase, lowercase, a digit, and a special character.");
        }
    }
}
