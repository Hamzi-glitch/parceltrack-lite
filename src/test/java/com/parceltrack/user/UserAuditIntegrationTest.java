package com.parceltrack.user;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class UserAuditIntegrationTest {

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;
    @Autowired UserService userService;
    @Autowired JdbcTemplate jdbc;

    private static final String ADMIN = "admin@parceltrack.local";

    @BeforeEach
    void resetLockoutRows() {
        jdbc.update("delete from audit_logs");
        setDemoPasswordRequirement(false);
    }

    @AfterEach
    void restoreDemoPasswordRequirement() {
        setDemoPasswordRequirement(true);
    }

    private void setDemoPasswordRequirement(boolean mustChangePassword) {
        for (String email : new String[] {
                "admin@parceltrack.local", "rider@parceltrack.local", "seller@parceltrack.local"
        }) {
            users.findByEmailIgnoreCase(email).ifPresent(user -> {
                user.setMustChangePassword(mustChangePassword);
                users.save(user);
            });
        }
    }

    @Test
    void weakPasswordIsRejected() {
        assertThat(org.assertj.core.api.Assertions.catchThrowable(
                () -> userService.registerSeller("Weak", "weak@parceltrack.local", "password123")))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("uppercase");

        assertThat(users.existsByEmailIgnoreCase("weak@parceltrack.local")).isFalse();
    }

    @Test
    void repeatedFailuresLockAccountAndAuditSuccessAndFailure() throws Exception {
        String email = "locked@parceltrack.local";
        userService.registerSeller("Locked", email, "Locked12345!");

        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/login").param("username", email)
                            .param("password", "Wrong12345!")
                            .with(csrf()))
                    .andExpect(redirectedUrl("/login?error"));
        }

        User locked = users.findByEmailIgnoreCase(email).orElseThrow();
        assertThat(locked.getFailedLoginAttempts()).isEqualTo(5);
        assertThat(locked.isLockedAt(java.time.LocalDateTime.now())).isTrue();

        mvc.perform(post("/login").param("username", email)
                        .param("password", "Locked12345!")
                        .with(csrf()))
                .andExpect(redirectedUrl("/login?error"));

        Integer failed = jdbc.queryForObject(
                "select count(*) from audit_logs where event_type = 'LOGIN_FAILED'", Integer.class);
        Integer lockedEvents = jdbc.queryForObject(
                "select count(*) from audit_logs where event_type = 'ACCOUNT_LOCKED'", Integer.class);
        assertThat(failed).isEqualTo(6);
        assertThat(lockedEvents).isEqualTo(1);
    }

    /**
     * On MySQL, the failure handler locked the user row and then wrote the audit row in a second
     * transaction whose foreign key to users waited on that same lock: every wrong password for a
     * real account hung for innodb_lock_wait_timeout (50 s) and the audit row was lost. H2 does
     * not reproduce it; run this suite against MySQL (see .github/workflows/tests.yml).
     */
    @Test
    void failedLoginForAKnownAccountIsAuditedPromptlyAgainstThatUser() throws Exception {
        String email = "wrong-once-" + UUID.randomUUID() + "@parceltrack.local";
        userService.registerSeller("Wrong Once", email, "WrongOnce123!");
        Long userId = users.findByEmailIgnoreCase(email).orElseThrow().getId();

        long started = System.nanoTime();
        mvc.perform(post("/login").param("username", email)
                        .param("password", "NotThePassword1!")
                        .with(csrf()))
                .andExpect(redirectedUrl("/login?error"));
        long elapsedMillis = (System.nanoTime() - started) / 1_000_000;

        Integer audited = jdbc.queryForObject(
                "select count(*) from audit_logs where event_type = 'LOGIN_FAILED' and user_id = ?",
                Integer.class, userId);
        assertThat(audited).isEqualTo(1);
        assertThat(elapsedMillis).isLessThan(10_000);
        assertThat(users.findByEmailIgnoreCase(email).orElseThrow().getFailedLoginAttempts()).isEqualTo(1);
    }

    /** Found by exploratory testing: these used to end in a 500 error page. */
    @Test
    void tooShortOrTooLongNewPasswordShowsAMessageNotAnError() throws Exception {
        String email = "length-check-" + UUID.randomUUID() + "@parceltrack.local";
        String original = "LengthCheck123!";
        userService.registerSeller("Length Check", email, original);
        String hashBefore = users.findByEmailIgnoreCase(email).orElseThrow().getPasswordHash();

        for (String newPassword : new String[] {"Sh0rt!", "Aa1!" + "y".repeat(300)}) {
            mvc.perform(post("/change-password")
                            .param("currentPassword", original)
                            .param("newPassword", newPassword)
                            .param("confirmPassword", newPassword)
                            .with(user(email).roles("SELLER"))
                            .with(csrf()))
                    .andExpect(status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.view()
                            .name("auth/change-password"))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.model()
                            .attribute("error", "New password must be 10 to 100 characters."));
        }
        assertThat(users.findByEmailIgnoreCase(email).orElseThrow().getPasswordHash()).isEqualTo(hashBefore);
    }

    @Test
    void successfulLoginIsAuditedWithoutPassword() throws Exception {
        String email = "success@parceltrack.local";
        userService.registerSeller("Success", email, "Success12345!");

        mvc.perform(post("/login").param("username", email)
                        .param("password", "Success12345!")
                        .with(csrf()))
                .andExpect(redirectedUrl("/dashboard"));

        Integer success = jdbc.queryForObject(
                "select count(*) from audit_logs where event_type = 'LOGIN_SUCCESS'", Integer.class);
        assertThat(success).isEqualTo(1);
    }

    @Test
    void temporaryRiderMustChangePasswordBeforeAccessingOtherPages() throws Exception {
        String email = "temporary-" + UUID.randomUUID() + "@parceltrack.local";
        String temporaryPassword = "TempRider123!";
        userService.createRider(ADMIN, "Temporary Rider", email, temporaryPassword);

        MockHttpSession session = (MockHttpSession) mvc.perform(post("/login")
                        .param("username", email)
                        .param("password", temporaryPassword)
                        .with(csrf()))
                .andExpect(redirectedUrl("/change-password"))
                .andReturn()
                .getRequest()
                .getSession();

        mvc.perform(get("/rider/parcels").session(session))
                .andExpect(redirectedUrl("/change-password"));
        mvc.perform(get("/change-password").session(session))
                .andExpect(status().isOk());
        mvc.perform(get("/css/app.css").session(session))
                .andExpect(status().isOk());

        mvc.perform(post("/change-password")
                        .param("currentPassword", "WrongCurrent123!")
                        .param("newPassword", "Permanent123!")
                        .param("confirmPassword", "Permanent123!")
                        .with(csrf())
                        .session(session))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.view()
                        .name("auth/change-password"));
        assertThat(users.findByEmailIgnoreCase(email).orElseThrow().isMustChangePassword()).isTrue();

        mvc.perform(post("/change-password")
                        .param("currentPassword", temporaryPassword)
                        .param("newPassword", "Permanent123!")
                        .param("confirmPassword", "Permanent123!")
                        .with(csrf())
                        .session(session))
                .andExpect(redirectedUrl("/dashboard?passwordChanged"));

        assertThat(users.findByEmailIgnoreCase(email).orElseThrow().isMustChangePassword()).isFalse();
        mvc.perform(get("/dashboard").session(session))
                .andExpect(redirectedUrl("/rider/parcels"));
    }

    @Test
    void pendingPasswordChangeDoesNotPreventLogout() throws Exception {
        String email = "pending-logout-" + UUID.randomUUID() + "@parceltrack.local";
        userService.createRider(ADMIN, "Pending Logout", email, "TempRider123!");
        MockHttpSession session = (MockHttpSession) mvc.perform(post("/login")
                        .param("username", email)
                        .param("password", "TempRider123!")
                        .with(csrf()))
                .andExpect(redirectedUrl("/change-password"))
                .andReturn()
                .getRequest()
                .getSession();

        mvc.perform(post("/logout").with(csrf()).session(session))
                .andExpect(redirectedUrl("/login?logout"));
    }

    @Test
    void sqlInjectionUsernameIsRejectedAsNormalLoginFailure() throws Exception {
        mvc.perform(post("/login")
                        .param("username", "' OR '1'='1")
                        .param("password", "anything")
                        .with(csrf()))
                .andExpect(redirectedUrl("/login?error"));
    }

    @Test
    void wrongRoleCannotOpenProtectedPages() throws Exception {
        mvc.perform(get("/admin/dashboard").with(user("seller@parceltrack.local").roles("SELLER")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/rider/parcels").with(user("seller@parceltrack.local").roles("SELLER")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/seller/parcels").with(user("rider@parceltrack.local").roles("RIDER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void overlongRegistrationInputIsRejected() throws Exception {
        mvc.perform(post("/register")
                        .param("fullName", "A".repeat(101))
                        .param("email", "person@parceltrack.local")
                        .param("password", "Valid12345!")
                        .param("confirmPassword", "Valid12345!")
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.view().name("auth/register"));
    }

    @Test
    void sellerRegistrationAliasIsAvailableToAnonymousVisitors() throws Exception {
        String email = "guest-registration-" + UUID.randomUUID() + "@parceltrack.local";

        mvc.perform(get("/seller/register"))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.view()
                        .name("auth/register"));
        mvc.perform(post("/seller/register")
                        .param("fullName", "Guest Seller")
                        .param("email", email)
                        .param("password", "GuestSeller123!")
                        .param("confirmPassword", "GuestSeller123!")
                        .with(csrf()))
                .andExpect(redirectedUrl("/login?registered"));

        assertThat(users.findByEmailIgnoreCase(email))
                .isPresent()
                .get()
                .extracting(User::getRole)
                .isEqualTo(Role.SELLER);
    }

    @Test
    void logoutInvalidatesTheOldSession() throws Exception {
        MockHttpSession session = (MockHttpSession) mvc.perform(
                        post("/login").param("username", "seller@parceltrack.local")
                                .param("password", "Seller12345!")
                                .with(csrf()))
                .andExpect(redirectedUrl("/dashboard"))
                .andReturn()
                .getRequest()
                .getSession();

        mvc.perform(post("/logout").with(csrf()).session(session))
                .andExpect(status().is3xxRedirection())
                .andExpect(redirectedUrl("/login?logout"));

        mvc.perform(get("/seller/parcels").session(session))
                .andExpect(redirectedUrl("/login"));
    }

    @Test
    void riderCreationEscapesScriptInputAsText() throws Exception {
        mvc.perform(post("/admin/riders")
                        .param("fullName", "<script>alert('xss')</script>")
                        .param("email", "script@parceltrack.local")
                        .param("password", "Script12345!")
                        .with(user(ADMIN).roles("ADMIN"))
                        .with(csrf()))
                .andExpect(redirectedUrl("/admin/dashboard?created"));

        mvc.perform(get("/admin/dashboard")
                        .with(user(ADMIN).roles("ADMIN")))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(org.hamcrest.Matchers.containsString("&lt;script&gt;")))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers
                                .containsString("<script>alert"))));
    }
}
