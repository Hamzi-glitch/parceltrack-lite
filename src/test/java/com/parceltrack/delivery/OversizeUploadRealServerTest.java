package com.parceltrack.delivery;

import com.parceltrack.user.User;
import com.parceltrack.user.UserRepository;
import com.parceltrack.user.UserService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.io.ByteArrayOutputStream;
import java.net.CookieManager;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Oversize uploads through a REAL embedded Tomcat. MockMvc cannot show this bug: Tomcat 11
 * fails while Spring Security's CSRF filter reads the form fields, before any controller runs,
 * so the Rider got a bare 413 error page instead of the "too large" message.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "app.upload-dir=target/test-uploads")
class OversizeUploadRealServerTest {

    private static final Pattern CSRF = Pattern.compile("name=\"_csrf\"\\s+value=\"([^\"]+)\"");
    private static final String RIDER_EMAIL = "oversize-test-rider@parceltrack.local";
    private static final String RIDER_PASSWORD = "OversizeTest123!";

    @LocalServerPort int port;
    @Autowired UserService userService;
    @Autowired UserRepository userRepository;

    private final HttpClient http = HttpClient.newBuilder()
            .cookieHandler(new CookieManager())
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    private String url(String path) {
        return "http://localhost:" + port + path;
    }

    private String csrfFrom(String path) throws Exception {
        String page = http.send(HttpRequest.newBuilder(URI.create(url(path))).build(),
                HttpResponse.BodyHandlers.ofString()).body();
        Matcher m = CSRF.matcher(page);
        assertThat(m.find()).as("CSRF token on " + path).isTrue();
        return m.group(1);
    }

    /**
     * A dedicated Rider who has already changed their temporary password, so the login is not
     * redirected to /change-password and the test does not depend on the demo-user seed data.
     */
    @BeforeEach
    void createRider() {
        User rider = userRepository.findByEmailIgnoreCase(RIDER_EMAIL)
                .orElseGet(() -> userService.createRider("admin@parceltrack.local", "Oversize Test Rider", RIDER_EMAIL, RIDER_PASSWORD));
        rider.setMustChangePassword(false);
        userRepository.save(rider);
    }

    private void loginAsRider() throws Exception {
        String token = csrfFrom("/login");
        String form = "username=" + URLEncoder.encode(RIDER_EMAIL, StandardCharsets.UTF_8)
                + "&password=" + URLEncoder.encode(RIDER_PASSWORD, StandardCharsets.UTF_8)
                + "&_csrf=" + URLEncoder.encode(token, StandardCharsets.UTF_8);
        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url("/login")))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
        assertThat(r.headers().firstValue("Location").orElse("")).doesNotContain("error");
    }

    /** Multipart body exactly as a browser form sends it: _csrf field first, then the file. */
    private static byte[] multipart(String boundary, String csrf, int fileSize) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        String head = "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"_csrf\"\r\n\r\n" + csrf + "\r\n"
                + "--" + boundary + "\r\n"
                + "Content-Disposition: form-data; name=\"photo\"; filename=\"big.png\"\r\n"
                + "Content-Type: image/png\r\n\r\n";
        out.writeBytes(head.getBytes(StandardCharsets.UTF_8));
        out.writeBytes(new byte[fileSize]);
        out.writeBytes(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
        return out.toByteArray();
    }

    /**
     * 2.5 MB is over the 2 MB file limit; 3.2 MB is also over the 3 MB request limit, so Tomcat
     * rejects it before reading the body; 8 MB is a typical phone photo. In every case the Rider
     * must get the redirect, not a connection reset because Tomcat refused to read the rest.
     */
    @ParameterizedTest(name = "{0} byte upload to {1}")
    @CsvSource({"2500000, proof", "3200000, proof", "8000000, proof",
                "2500000, status", "3200000, status", "8000000, status"})
    void oversizeProofUploadRedirectsBackWithAFriendlyMessage(int fileSize, String action) throws Exception {
        loginAsRider();
        String csrf = csrfFrom("/rider/parcels");
        String boundary = "----m3test" + System.nanoTime();

        HttpResponse<String> r = http.send(HttpRequest.newBuilder(URI.create(url("/rider/parcels/101/" + action)))
                        .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                        .POST(HttpRequest.BodyPublishers.ofByteArray(multipart(boundary, csrf, fileSize)))
                        .build(),
                HttpResponse.BodyHandlers.ofString());

        assertThat(r.statusCode()).isEqualTo(302);
        assertThat(r.headers().firstValue("Location").orElse(""))
                .endsWith("/rider/parcels/101?upload=too-large");
    }
}
