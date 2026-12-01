package com.parceltrack.parcel;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Master plan M2 test: "repeated or guessed tracking numbers are rate limited with a generic response".
 * Runs through the real security filter chain. Each test uses its own client address, because the
 * limiter's counts are shared by every test in the same Spring context.
 */
@SpringBootTest(properties = "app.upload-dir=target/test-uploads")
@AutoConfigureMockMvc
class TrackingRateLimitIntegrationTest {

    private static final String GUESS = "PT-AAAA-BBBB-CCCC"; // well formed, does not exist
    private static final String TOO_MANY = "Too many tracking lookups";

    @Autowired MockMvc mvc;
    @Autowired JdbcTemplate jdbc;

    private static RequestPostProcessor from(String address) {
        return request -> {
            request.setRemoteAddr(address);
            return request;
        };
    }

    private int rateLimitAuditRows() {
        Integer n = jdbc.queryForObject(
                "select count(*) from audit_logs where event_type = 'TRACKING_RATE_LIMITED'", Integer.class);
        return n == null ? 0 : n;
    }

    @Test
    void guessingIsStoppedAfterTenLookupsWithAGenericMessage() throws Exception {
        int auditBefore = rateLimitAuditRows();

        for (int i = 0; i < 10; i++) {
            mvc.perform(get("/track").param("number", GUESS).with(from("203.0.113.10")))
                    .andExpect(status().isNotFound());
        }
        String body = mvc.perform(get("/track").param("number", GUESS).with(from("203.0.113.10")))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().string("Retry-After", "60"))
                .andExpect(content().string(org.hamcrest.Matchers.containsString(TOO_MANY)))
                .andReturn().getResponse().getContentAsString();

        // Generic: it neither says "not found" nor repeats what was typed.
        assertThat(body).doesNotContain("could not find").doesNotContain(GUESS);

        // More attempts stay refused, but only one audit row is written per window.
        for (int i = 0; i < 5; i++) {
            mvc.perform(get("/track").param("number", GUESS).with(from("203.0.113.10")))
                    .andExpect(status().isTooManyRequests());
        }
        assertThat(rateLimitAuditRows()).isEqualTo(auditBefore + 1);
    }

    @Test
    void aFakeForwardedForHeaderDoesNotResetTheLimit() throws Exception {
        for (int i = 0; i < 10; i++) {
            mvc.perform(get("/track").param("number", GUESS).with(from("203.0.113.20"))
                            .header("X-Forwarded-For", "198.51.100." + i))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(get("/track").param("number", GUESS).with(from("203.0.113.20"))
                        .header("X-Forwarded-For", "198.51.100.99"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void anotherClientIsNotAffected() throws Exception {
        for (int i = 0; i < 11; i++) {
            mvc.perform(get("/track").param("number", GUESS).with(from("203.0.113.30")));
        }
        mvc.perform(get("/track").param("number", GUESS).with(from("203.0.113.31")))
                .andExpect(status().isNotFound());
    }

    @Test
    void openingTheEmptyFormIsNotCounted() throws Exception {
        for (int i = 0; i < 20; i++) {
            mvc.perform(get("/track").with(from("203.0.113.40"))).andExpect(status().isOk());
        }
        mvc.perform(get("/track").param("number", GUESS).with(from("203.0.113.40")))
                .andExpect(status().isNotFound());
    }
}
