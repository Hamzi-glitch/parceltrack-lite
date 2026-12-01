package com.parceltrack.parcel;

import com.parceltrack.audit.AuditEvent;
import com.parceltrack.audit.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import java.util.Optional;

/**
 * Public tracking page: no login. It only ever receives a TrackingView (status history), never a
 * Parcel. A malformed number and an unknown number give the same generic answer.
 * Lookups are rate limited per client address (TrackingRateLimiter) to stop guessing.
 */
@Controller
public class TrackingController {

    private final TrackingService trackingService;
    private final TrackingRateLimiter rateLimiter;
    private final AuditService auditService;

    public TrackingController(TrackingService trackingService, TrackingRateLimiter rateLimiter,
                              AuditService auditService) {
        this.trackingService = trackingService;
        this.rateLimiter = rateLimiter;
        this.auditService = auditService;
    }

    @GetMapping("/track")
    public String track(@RequestParam(value = "number", required = false) String number,
                        Model model, HttpServletRequest request, HttpServletResponse response) {
        if (number == null || number.isBlank()) {
            return "tracking/track"; // just the empty form; not a lookup, so not counted
        }

        // Real connection address only. X-Forwarded-For is never read, because a client can fake it.
        TrackingRateLimiter.Decision decision = rateLimiter.check(request.getRemoteAddr());
        if (decision != TrackingRateLimiter.Decision.ALLOWED) {
            if (decision == TrackingRateLimiter.Decision.REFUSED_FIRST) {
                // One row per client per window. No IP address or typed number is stored (data minimisation).
                auditService.recordRejected(null, AuditEvent.TRACKING_RATE_LIMITED, null, null);
            }
            response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
            response.setHeader(HttpHeaders.RETRY_AFTER, String.valueOf(rateLimiter.windowSeconds()));
            model.addAttribute("rateLimited", true);
            return "tracking/track";
        }

        Optional<TrackingService.TrackingView> view = trackingService.find(number);
        if (view.isPresent()) {
            model.addAttribute("view", view.get());
        } else {
            // Same page, same message and same status for every kind of miss. The typed value is not echoed back.
            response.setStatus(HttpStatus.NOT_FOUND.value());
            model.addAttribute("notFound", true);
        }
        return "tracking/track";
    }
}
