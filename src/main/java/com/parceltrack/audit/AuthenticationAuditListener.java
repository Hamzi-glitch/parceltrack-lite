package com.parceltrack.audit;

import com.parceltrack.user.User;
import com.parceltrack.user.UserRepository;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.event.AbstractAuthenticationFailureEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.security.authentication.event.LogoutSuccessEvent;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

@Component
public class AuthenticationAuditListener {

    private final AuditService auditService;
    private final UserRepository userRepository;

    public AuthenticationAuditListener(AuditService auditService, UserRepository userRepository) {
        this.auditService = auditService;
        this.userRepository = userRepository;
    }

    @EventListener
    public void onAuthenticationSuccess(AuthenticationSuccessEvent event) {
        auditService.record(userId(event.getAuthentication()), AuditEvent.LOGIN_SUCCESS, null, null);
    }

    @EventListener
    public void onAuthenticationFailure(AbstractAuthenticationFailureEvent event) {
        auditService.recordRejected(userId(event.getAuthentication()), AuditEvent.LOGIN_FAILED, null, null);
    }

    @EventListener
    public void onLogoutSuccess(LogoutSuccessEvent event) {
        auditService.record(userId(event.getAuthentication()), AuditEvent.LOGOUT, null, null);
    }

    private Long userId(Authentication authentication) {
        if (authentication == null || authentication.getName() == null) {
            return null;
        }
        String username = authentication.getName().trim();
        if (username.isEmpty()) {
            return null;
        }
        return userRepository.findByEmailIgnoreCase(username)
                .map(User::getId)
                .orElse(null);
    }
}
