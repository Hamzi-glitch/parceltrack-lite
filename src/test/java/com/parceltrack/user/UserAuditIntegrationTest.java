package com.parceltrack.user;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UserAuditIntegrationTest {

    private static final String ADMIN_EMAIL = "admin@parceltrack.local";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired UserService userService;

    @Test
    void successfulLoginAndLogoutAreAuditedByAccountId() throws Exception {
        String email = uniqueEmail("auth");
        User account = userService.registerSeller("Audit Test", email, "CorrectPass123");

        mvc.perform(post("/login").param("username", email).param("password", "CorrectPass123").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard"));

        mvc.perform(post("/logout").with(user(email).roles("SELLER")).with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));

        assertThat(eventCount(account.getId(), "LOGIN_SUCCESS")).isEqualTo(1);
        assertThat(eventCount(account.getId(), "LOGOUT")).isEqualTo(1);
    }

    @Test
    void failedKnownAndUnknownLoginsAreAuditedWithoutStoringEmails() throws Exception {
        String email = uniqueEmail("failed");
        User account = userService.registerSeller("Audit Test", email, "CorrectPass123");
        int unknownFailuresBefore = jdbc.queryForObject(
                "select count(*) from audit_logs where user_id is null and event_type = 'LOGIN_FAILED'",
                Integer.class);

        mvc.perform(post("/login").param("username", email).param("password", "WrongPass123").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));

        String unknownEmail = uniqueEmail("unknown");
        mvc.perform(post("/login").param("username", unknownEmail).param("password", "WrongPass123").with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?error"));

        assertThat(eventCount(account.getId(), "LOGIN_FAILED")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_logs where user_id is null and event_type = 'LOGIN_FAILED'",
                Integer.class)).isEqualTo(unknownFailuresBefore + 1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_logs where user_id is null and event_type = 'LOGIN_FAILED' " +
                        "and target_type is null and target_id is null",
                Integer.class)).isEqualTo(unknownFailuresBefore + 1);
    }

    @Test
    void sellerRegistrationRiderCreationAndPasswordChangeAreAudited() throws Exception {
        String sellerEmail = uniqueEmail("registered");
        mvc.perform(post("/register")
                        .param("fullName", "New Seller")
                        .param("email", sellerEmail)
                        .param("password", "SellerPass123")
                        .param("confirmPassword", "SellerPass123")
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?registered"));

        User seller = users.findByEmailIgnoreCase(sellerEmail).orElseThrow();
        assertThat(eventCount(seller.getId(), "SELLER_REGISTERED")).isEqualTo(1);

        mvc.perform(post("/change-password")
                        .param("currentPassword", "SellerPass123")
                        .param("newPassword", "SellerNewPass123")
                        .param("confirmPassword", "SellerNewPass123")
                        .with(user(sellerEmail).roles("SELLER"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/dashboard?passwordChanged"));
        assertThat(eventCount(seller.getId(), "PASSWORD_CHANGED")).isEqualTo(1);

        String riderEmail = uniqueEmail("rider");
        User admin = users.findByEmailIgnoreCase(ADMIN_EMAIL).orElseThrow();
        mvc.perform(post("/admin/riders")
                        .param("fullName", "New Rider")
                        .param("email", riderEmail)
                        .param("password", "RiderPass123")
                        .with(SecurityMockMvcRequestPostProcessors.user(ADMIN_EMAIL).roles("ADMIN"))
                        .with(csrf()))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/admin/dashboard?created"));

        User rider = users.findByEmailIgnoreCase(riderEmail).orElseThrow();
        assertThat(eventCount(admin.getId(), "RIDER_CREATED")).isEqualTo(1);
        assertThat(jdbc.queryForObject(
                "select count(*) from audit_logs where user_id = ? and event_type = 'RIDER_CREATED' " +
                        "and target_type = 'USER' and target_id = ?",
                Integer.class, admin.getId(), rider.getId())).isEqualTo(1);
    }

    private int eventCount(Long userId, String eventType) {
        return jdbc.queryForObject(
                "select count(*) from audit_logs where user_id = ? and event_type = ?",
                Integer.class, userId, eventType);
    }

    private String uniqueEmail(String prefix) {
        return prefix + "-" + UUID.randomUUID() + "@example.test";
    }
}
