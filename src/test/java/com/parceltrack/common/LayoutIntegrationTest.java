package com.parceltrack.common;

import com.parceltrack.user.UserRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The shared layout: role-aware header, account menu and light/dark theme on every page. */
@SpringBootTest
@AutoConfigureMockMvc
class LayoutIntegrationTest {

    private static final String ADMIN = "admin@parceltrack.local";
    private static final String RIDER = "rider@parceltrack.local";
    private static final String SELLER = "seller@parceltrack.local";

    @Autowired MockMvc mvc;
    @Autowired UserRepository users;

    @BeforeEach
    void setUp() { setPasswordRequirement(false); }

    @AfterEach
    void tearDown() { setPasswordRequirement(true); }

    private void setPasswordRequirement(boolean required) {
        for (String email : new String[] {ADMIN, RIDER, SELLER}) {
            users.findByEmailIgnoreCase(email).ifPresent(u -> {
                u.setMustChangePassword(required);
                users.save(u);
            });
        }
    }

    private static RequestPostProcessor admin() { return user(ADMIN).roles("ADMIN"); }
    private static RequestPostProcessor rider() { return user(RIDER).roles("RIDER"); }
    private static RequestPostProcessor seller() { return user(SELLER).roles("SELLER"); }

    private static String body(ResultActions result) throws Exception {
        return result.andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
    }

    @Test
    void adminSeesDashboardAndAssignParcelsLinks() throws Exception {
        String html = body(mvc.perform(get("/admin/dashboard").with(admin())));
        assertThat(html).containsPattern("href=\"/admin/dashboard\"[^>]*>\\s*Dashboard\\s*</a>");
        assertThat(html).containsPattern("href=\"/admin/parcels\"[^>]*>\\s*Assign parcels\\s*</a>");
        assertThat(html).doesNotContainPattern(">\\s*Admin\\s*</a>");
    }

    @Test
    void riderDoesNotSeeAdminLinks() throws Exception {
        String html = body(mvc.perform(get("/rider/parcels").with(rider())));
        assertThat(html).contains("My deliveries").doesNotContain("Assign parcels");
    }

    @Test
    void everyPageLoadsThemeScriptAndToggle() throws Exception {
        for (String path : new String[] {"/login", "/"}) {
            String html = body(mvc.perform(get(path)));
            assertThat(html).as(path).contains("/js/theme.js").contains("data-theme-toggle")
                    .contains("/js/theme-toggle.js");
            assertThat(html.indexOf("/js/theme.js")).as(path + ": theme.js runs in <head>")
                    .isLessThan(html.indexOf("</head>"));
        }
    }

    @Test
    void accountMenuShowsRoleBadgeAndLogout() throws Exception {
        String html = body(mvc.perform(get("/admin/dashboard").with(admin())));
        assertThat(html).contains("aria-label=\"Account menu\"");
        assertThat(html).containsPattern("class=\"[^\"]*pt-role-badge[^\"]*\"[^>]*>\\s*Admin\\s*<");
        assertThat(html).contains("Log out").contains("href=\"/change-password\"");
    }

    @Test
    @Sql("/m3/parcels-h2.sql")
    void adminParcelListColoursBadgesByStatus() throws Exception {
        String html = body(mvc.perform(get("/admin/parcels").with(admin())));
        assertThat(html).containsPattern("class=\"[^\"]*status-badge[^\"]*status-REGISTERED");
    }

    @Test
    @Sql("/m3/parcels-h2.sql")
    void dashboardCountsUseStatusColours() throws Exception {
        String html = body(mvc.perform(get("/admin/dashboard").with(admin())));
        assertThat(html).contains("status-text-DELIVERED").contains("status-text-FAILED");
    }

    /** The tab for the page you are on is marked active (and aria-current), and only that one. */
    @Test
    void headerHighlightsTheCurrentTab() throws Exception {
        String dashboard = body(mvc.perform(get("/admin/dashboard").with(admin())));
        assertThat(dashboard).containsPattern(
                "class=\"nav-link active\" href=\"/admin/dashboard\" aria-current=\"page\"");
        assertThat(dashboard).containsPattern("class=\"nav-link\" href=\"/admin/parcels\"");
        assertThat(dashboard).containsPattern("class=\"nav-link\" href=\"/track\"");

        String assign = body(mvc.perform(get("/admin/parcels").with(admin())));
        assertThat(assign).containsPattern("class=\"nav-link active\" href=\"/admin/parcels\"");
        assertThat(assign).containsPattern("class=\"nav-link\" href=\"/admin/dashboard\"");

        String track = body(mvc.perform(get("/track")));
        assertThat(track).containsPattern("class=\"nav-link active\" href=\"/track\"");

        String home = body(mvc.perform(get("/")));
        assertThat(home).doesNotContain("nav-link active").doesNotContain("aria-current");
    }

    /** Sellers don't get the "Track a parcel" tab; Riders, Admins and visitors still do. */
    @Test
    void trackTabHiddenForSellerOnly() throws Exception {
        String seller = body(mvc.perform(get("/seller/parcels").with(seller())));
        assertThat(seller).doesNotContain("href=\"/track\"").contains("My parcels");
        assertThat(seller).containsPattern("class=\"nav-link active\" href=\"/seller/parcels\"");

        assertThat(body(mvc.perform(get("/rider/parcels").with(rider())))).contains("href=\"/track\"");
        assertThat(body(mvc.perform(get("/admin/dashboard").with(admin())))).contains("href=\"/track\"");
        assertThat(body(mvc.perform(get("/")))).contains("href=\"/track\"");
    }

    /** The page itself stays public: hiding the tab is not an access rule. */
    @Test
    void sellerCanStillOpenTrackingPage() throws Exception {
        body(mvc.perform(get("/track").with(seller())));
    }

    @Test
    void errorPagesGetThemeAndNarrowCard() throws Exception {
        String html = mvc.perform(get("/no-such-page").with(admin())).andExpect(status().isNotFound())
                .andReturn().getResponse().getContentAsString();
        assertThat(html).contains("/js/theme.js").contains("data-theme-toggle");
        assertThat(html).containsPattern("class=\"[^\"]*\\bpt-narrow\\b[^\"]*\"");
    }
}
