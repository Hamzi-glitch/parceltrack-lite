package com.parceltrack.user;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServiceDuplicateEmailTest {

    private static final String EMAIL_EXISTS = "An account with this email already exists.";
    private static final String ADMIN_EMAIL = "admin@example.com";

    @Test
    void translatesConcurrentDuplicateEmailInsertForSellersAndRiders() {
        UserRepository userRepository = mock(UserRepository.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(userRepository.existsByEmailIgnoreCase(anyString())).thenReturn(false);
        when(userRepository.findByEmailIgnoreCase(ADMIN_EMAIL)).thenReturn(Optional.of(adminUser()));
        when(passwordEncoder.encode(anyString())).thenReturn("encoded-password");
        when(userRepository.saveAndFlush(any(User.class)))
                .thenThrow(new DataIntegrityViolationException("unique email constraint"));
        UserService userService = new UserService(userRepository, passwordEncoder);

        assertThatThrownBy(() -> userService.registerSeller(
                "Seller", "seller@example.com", "SellerPassword123!"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(EMAIL_EXISTS);
        assertThatThrownBy(() -> userService.createRider(ADMIN_EMAIL,
                "Rider", "rider@example.com", "RiderPassword123!"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(EMAIL_EXISTS);

        verify(userRepository, org.mockito.Mockito.times(2)).saveAndFlush(any(User.class));
    }

    @Test
    void existingEmailPrecheckKeepsFriendlyErrorWithoutAttemptingInsert() {
        UserRepository userRepository = mock(UserRepository.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        when(userRepository.existsByEmailIgnoreCase(anyString())).thenReturn(true);
        UserService userService = new UserService(userRepository, passwordEncoder);

        assertThatThrownBy(() -> userService.registerSeller(
                "Seller", "seller@example.com", "SellerPassword123!"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage(EMAIL_EXISTS);

        verify(userRepository, never()).saveAndFlush(any(User.class));
    }

    private static User adminUser() {
        User admin = new User();
        admin.setEmail(ADMIN_EMAIL);
        admin.setRole(Role.ADMIN);
        return admin;
    }
}
