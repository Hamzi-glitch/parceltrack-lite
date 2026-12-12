package com.parceltrack.user;

import com.parceltrack.audit.AuditEvent;
import com.parceltrack.audit.AuditService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
public class LoginAttemptService {

    public static final int MAX_FAILED_ATTEMPTS = 5;
    public static final long LOCK_MINUTES = 15;

    private final UserRepository userRepository;
    private final AuditService auditService;

    public LoginAttemptService(UserRepository userRepository, AuditService auditService) {
        this.userRepository = userRepository;
        this.auditService = auditService;
    }

    @Transactional
    public void recordFailure(String email) {
        User user = userRepository.findByEmailIgnoreCaseForUpdate(normalize(email)).orElse(null);
        if (user == null) {
            auditService.recordRejectedAfterTransaction(null, AuditEvent.LOGIN_FAILED, null, null);
            return;
        }

        auditService.recordRejectedAfterTransaction(user.getId(), AuditEvent.LOGIN_FAILED, null, null);
        LocalDateTime now = LocalDateTime.now();
        if (user.isLockedAt(now)) {
            return;
        }

        int attempts = user.getFailedLoginAttempts() + 1;
        user.setFailedLoginAttempts(attempts);
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            user.setLockedUntil(now.plusMinutes(LOCK_MINUTES));
            auditService.recordRejectedAfterTransaction(user.getId(), AuditEvent.ACCOUNT_LOCKED, null, null);
        }
        userRepository.save(user);
    }

    @Transactional
    public boolean recordSuccess(String email) {
        return userRepository.findByEmailIgnoreCase(normalize(email)).map(user -> {
            user.setFailedLoginAttempts(0);
            user.setLockedUntil(null);
            userRepository.save(user);
            auditService.record(user.getId(), AuditEvent.LOGIN_SUCCESS, null, null);
            return user.isMustChangePassword();
        }).orElse(false);
    }

    private String normalize(String email) {
        return email == null ? "" : email.trim();
    }
}
