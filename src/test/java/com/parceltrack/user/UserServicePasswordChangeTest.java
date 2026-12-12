package com.parceltrack.user;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class UserServicePasswordChangeTest {

    private static final String EMAIL = "rider@example.com";
    private static final String TEMPORARY_PASSWORD = "Temporary12345!";

    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder(4);
    private User rider;
    private UserService userService;

    @BeforeEach
    void setUp() {
        UserRepository userRepository = mock(UserRepository.class);
        rider = new User();
        rider.setEmail(EMAIL);
        rider.setRole(Role.RIDER);
        rider.setPasswordHash(passwordEncoder.encode(TEMPORARY_PASSWORD));
        rider.setMustChangePassword(true);
        when(userRepository.findByEmailIgnoreCase(EMAIL)).thenReturn(Optional.of(rider));
        userService = new UserService(userRepository, passwordEncoder);
    }

    @Test
    void forcedChangeRejectsReusingTheTemporaryPassword() {
        String originalHash = rider.getPasswordHash();

        assertThatThrownBy(() -> userService.changePassword(EMAIL, TEMPORARY_PASSWORD, TEMPORARY_PASSWORD))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("The new password must be different from the current password.");

        assertThat(rider.isMustChangePassword()).isTrue();
        assertThat(rider.getPasswordHash()).isEqualTo(originalHash);
    }

    @Test
    void forcedChangeAcceptsADifferentPasswordAndClearsTheFlag() {
        userService.changePassword(EMAIL, TEMPORARY_PASSWORD, "BrandNew12345!");

        assertThat(rider.isMustChangePassword()).isFalse();
        assertThat(passwordEncoder.matches("BrandNew12345!", rider.getPasswordHash())).isTrue();
    }
}
