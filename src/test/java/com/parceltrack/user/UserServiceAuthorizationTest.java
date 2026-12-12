package com.parceltrack.user;

import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServiceAuthorizationTest {

    @Test
    void riderCreationRequiresAnAdminRoleInTheDatabase() {
        UserRepository userRepository = mock(UserRepository.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        User seller = new User();
        seller.setEmail("seller@example.com");
        seller.setRole(Role.SELLER);
        when(userRepository.findByEmailIgnoreCase("seller@example.com")).thenReturn(Optional.of(seller));
        UserService userService = new UserService(userRepository, passwordEncoder);

        assertThatThrownBy(() -> userService.createRider(
                "seller@example.com", "Rider", "rider@example.com", "RiderPassword123!"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Role not permitted");

        verify(userRepository, never()).existsByEmailIgnoreCase(anyString());
    }

    @Test
    void disabledAdminCannotCreateRiders() {
        UserRepository userRepository = mock(UserRepository.class);
        PasswordEncoder passwordEncoder = mock(PasswordEncoder.class);
        User admin = new User();
        admin.setEmail("admin@example.com");
        admin.setRole(Role.ADMIN);
        admin.setEnabled(false);
        when(userRepository.findByEmailIgnoreCase("admin@example.com")).thenReturn(Optional.of(admin));
        UserService userService = new UserService(userRepository, passwordEncoder);

        assertThatThrownBy(() -> userService.createRider(
                "admin@example.com", "Rider", "rider@example.com", "RiderPassword123!"))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessage("Role not permitted");

        verify(userRepository, never()).existsByEmailIgnoreCase(anyString());
    }
}
