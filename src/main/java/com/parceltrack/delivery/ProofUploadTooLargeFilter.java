package com.parceltrack.delivery;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.apache.tomcat.util.http.InvalidParameterException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.security.autoconfigure.web.servlet.SecurityFilterProperties;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import java.io.IOException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns an oversize proof-of-delivery upload into a redirect back to the parcel page with a
 * "too large" message.
 *
 * Why a filter: with Tomcat 11, a file over spring.servlet.multipart.max-file-size fails when the
 * form fields are first read, and Spring Security's CSRF filter reads them before any controller
 * runs. {@link UploadSizeExceptionHandler} therefore never sees it, and the Rider got a bare 413
 * error page. This filter runs just before Spring Security and only catches that one failure.
 *
 * It only redirects; it never touches data. The parcel page it redirects to still checks login,
 * role and assignment as usual.
 */
@Component
@Order(SecurityFilterProperties.DEFAULT_FILTER_ORDER - 1)
class ProofUploadTooLargeFilter extends OncePerRequestFilter {

    static final String TOO_LARGE_PARAM = "upload";
    static final String TOO_LARGE_VALUE = "too-large";

    private static final Logger log = LoggerFactory.getLogger(ProofUploadTooLargeFilter.class);
    private static final Pattern PROOF_URL = Pattern.compile("^/rider/parcels/(\\d{1,18})/(?:proof|status)$");

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || parcelIdOf(request) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            chain.doFilter(request, response);
        } catch (RuntimeException e) {
            if (!isUploadTooLarge(e) || response.isCommitted()) {
                throw e;
            }
            String parcelId = parcelIdOf(request);
            log.info("Oversize proof upload rejected for parcel {}", parcelId);
            response.sendRedirect(request.getContextPath() + "/rider/parcels/" + parcelId
                    + "?" + TOO_LARGE_PARAM + "=" + TOO_LARGE_VALUE);
        }
    }

    private static String parcelIdOf(HttpServletRequest request) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        Matcher m = PROOF_URL.matcher(path);
        return m.matches() ? m.group(1) : null;
    }

    static boolean isUploadTooLarge(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof MaxUploadSizeExceededException) {
                return true;
            }
            if (t instanceof InvalidParameterException ipe
                    && ipe.getErrorCode() == HttpStatus.PAYLOAD_TOO_LARGE.value()) {
                return true;
            }
            if (t.getCause() == t) {
                break;
            }
        }
        return false;
    }
}
