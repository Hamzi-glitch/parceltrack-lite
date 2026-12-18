package com.parceltrack.delivery;

import com.parceltrack.user.User;
import com.parceltrack.user.UserRepository;
import com.parceltrack.user.UserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * M3 audit logging: every successful delivery action leaves one audit_logs row, refused
 * attempts are recorded even though the request fails, and a rolled-back action leaves none.
 */
@SpringBootTest(properties = "app.upload-dir=target/test-uploads")
@AutoConfigureMockMvc
@Sql("/m3/parcels-h2.sql")
class DeliveryAuditIntegrationTest {

    private static final String ADMIN = "admin@parceltrack.local";
    private static final String RIDER = "rider@parceltrack.local";
    private static final String RIDER2 = "rider2@parceltrack.local";
    private static final String SELLER = "seller@parceltrack.local";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserRepository users;
    @Autowired UserService userService;

    @MockitoSpyBean DeliveryHistoryRepository historyRepository;

    private Long adminId;
    private Long riderId;
    private Long rider2Id;

    @BeforeEach
    void setUp() {
        setPasswordRequirement(false, ADMIN, RIDER, RIDER2, SELLER);
        if (!users.existsByEmailIgnoreCase(RIDER2)) {
            userService.createRider(ADMIN, "Second Rider", RIDER2, "Rider2Pass12345!");
        }
        adminId = users.findByEmailIgnoreCase(ADMIN).map(User::getId).orElseThrow();
        riderId = users.findByEmailIgnoreCase(RIDER).map(User::getId).orElseThrow();
        rider2Id = users.findByEmailIgnoreCase(RIDER2).map(User::getId).orElseThrow();
    }

    @AfterEach
    void restoreTemporaryPasswordRequirements() {
        setPasswordRequirement(true, ADMIN, RIDER, RIDER2, SELLER);
    }

    private void setPasswordRequirement(boolean required, String... emails) {
        for (String email : emails) {
            users.findByEmailIgnoreCase(email).ifPresent(user -> {
                user.setMustChangePassword(required);
                users.save(user);
            });
        }
    }

    private static RequestPostProcessor admin() { return user(ADMIN).roles("ADMIN"); }
    private static RequestPostProcessor rider() { return user(RIDER).roles("RIDER"); }
    private static RequestPostProcessor rider2() { return user(RIDER2).roles("RIDER"); }

    /** Audit rows in insertion order. */
    private List<Map<String, Object>> auditRows() {
        return jdbc.queryForList("select user_id, event_type, target_type, target_id from audit_logs order by id");
    }

    private List<String> eventTypes() {
        return auditRows().stream().map(r -> (String) r.get("event_type")).toList();
    }

    private void assign(long parcelId, long toRider) throws Exception {
        mvc.perform(post("/admin/parcels/{id}/assign", parcelId).param("riderId", String.valueOf(toRider))
                        .with(admin()).with(csrf()))
                .andExpect(redirectedUrl("/admin/parcels"));
    }

    /** Delivered always goes with a proof photo, as the Rider's form sends it. */
    private void riderSets(long parcelId, String newStatus) throws Exception {
        mvc.perform(multipart("/rider/parcels/{id}/status", parcelId)
                        .file(new MockMultipartFile("photo", "door.png", "image/png", TestImages.png(20, 20)))
                        .param("status", newStatus)
                        .with(rider()).with(csrf()))
                .andExpect(redirectedUrl("/rider/parcels/" + parcelId));
    }

    @Test
    void assignmentAndReassignmentAreAuditedWithTheAdminAndParcel() throws Exception {
        assign(101, riderId);
        assign(101, rider2Id);

        List<Map<String, Object>> rows = auditRows();
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("event_type", "PARCEL_ASSIGNED");
        assertThat(rows.get(1)).containsEntry("event_type", "PARCEL_REASSIGNED");
        for (Map<String, Object> row : rows) {
            assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(adminId);
            assertThat(row).containsEntry("target_type", "PARCEL");
            assertThat(((Number) row.get("target_id")).longValue()).isEqualTo(101L);
        }
    }

    @Test
    void everyStatusChangeIsAuditedWithTheRider() throws Exception {
        assign(101, riderId);
        riderSets(101, "OUT_FOR_DELIVERY");
        riderSets(101, "DELIVERED");

        assertThat(eventTypes()).containsExactly("PARCEL_ASSIGNED", "DELIVERY_STATUS_CHANGED",
                "DELIVERY_STATUS_CHANGED", "PROOF_UPLOADED");
        assertThat(((Number) auditRows().get(2).get("user_id")).longValue()).isEqualTo(riderId);
    }

    @Test
    void refusedStatusChangeWritesNoSuccessEvent() throws Exception {
        assign(101, riderId);
        riderSets(101, "DELIVERED"); // skipping OUT_FOR_DELIVERY is refused

        assertThat(eventTypes()).containsExactly("PARCEL_ASSIGNED");
    }

    @Test
    void rolledBackStatusChangeLeavesNoAuditRow() throws Exception {
        assign(101, riderId);
        doThrow(new DataAccessResourceFailureException("simulated database failure"))
                .when(historyRepository).save(any(DeliveryHistory.class));

        mvc.perform(post("/rider/parcels/101/status").param("status", "OUT_FOR_DELIVERY").with(rider()).with(csrf()))
                .andExpect(status().is5xxServerError());

        assertThat(eventTypes()).containsExactly("PARCEL_ASSIGNED");
    }

    @Test
    void idorAttemptOnAnotherRidersParcelIsRecordedButStillLooksLikeNotFound() throws Exception {
        assign(101, riderId);

        mvc.perform(get("/rider/parcels/101").with(rider2())).andExpect(status().isNotFound());
        mvc.perform(post("/rider/parcels/101/status").param("status", "OUT_FOR_DELIVERY")
                .with(rider2()).with(csrf())).andExpect(status().isNotFound());
        mvc.perform(get("/rider/parcels/999999").with(rider2())).andExpect(status().isNotFound());

        List<Map<String, Object>> denied = auditRows().stream()
                .filter(r -> "PARCEL_ACCESS_DENIED".equals(r.get("event_type"))).toList();
        assertThat(denied).hasSize(3);
        assertThat(denied).allSatisfy(r -> assertThat(((Number) r.get("user_id")).longValue()).isEqualTo(rider2Id));
        assertThat(denied.stream().map(r -> ((Number) r.get("target_id")).longValue()))
                .containsExactly(101L, 101L, 999999L);
    }

    @Test
    void proofUploadRejectionUploadAndViewingAreAudited() throws Exception {
        assign(101, riderId);
        riderSets(101, "OUT_FOR_DELIVERY");

        // A refused photo leaves the parcel Out for Delivery; it is audited as a possible attack.
        mvc.perform(multipart("/rider/parcels/101/status")
                        .file(new MockMultipartFile("photo", "shell.php", "application/x-php", "<?php ?>".getBytes()))
                        .param("status", "DELIVERED")
                        .with(rider()).with(csrf()))
                .andExpect(redirectedUrl("/rider/parcels/101"));
        riderSets(101, "DELIVERED");
        mvc.perform(get("/admin/parcels/101/proof").with(admin())).andExpect(status().isOk());

        assertThat(eventTypes()).endsWith("PROOF_UPLOAD_REJECTED", "DELIVERY_STATUS_CHANGED", "PROOF_UPLOADED",
                "PROOF_VIEWED");
        List<Map<String, Object>> rows = auditRows();
        Map<String, Object> viewed = rows.get(rows.size() - 1);
        assertThat(((Number) viewed.get("user_id")).longValue()).isEqualTo(adminId);
    }

    @Test
    void dashboardShowsRecentActivityWithTrackingNumbersButNoRecipientData() throws Exception {
        assign(102, riderId); // parcel 102's recipient name and address contain script tags
        mvc.perform(get("/rider/parcels/101").with(rider2())).andExpect(status().isNotFound());

        mvc.perform(get("/admin/dashboard").with(admin()))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("Recent activity")))
                .andExpect(content().string(containsString("Parcel assigned to a Rider")))
                .andExpect(content().string(containsString("PT-TEST-0102")))
                .andExpect(content().string(containsString("Access to a parcel not assigned to the user")))
                .andExpect(content().string(containsString("Second Rider")))
                .andExpect(content().string(not(containsString("<script>alert(1)</script>"))))
                .andExpect(content().string(not(containsString("&lt;script&gt;alert(1)"))));
    }

    @Test
    void ridersAndSellersCannotSeeTheActivityLog() throws Exception {
        mvc.perform(get("/admin/dashboard").with(rider())).andExpect(status().isForbidden());
        mvc.perform(get("/admin/dashboard").with(user("seller@parceltrack.local").roles("SELLER")))
                .andExpect(status().isForbidden());
    }
}
