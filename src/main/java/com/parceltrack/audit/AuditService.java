package com.parceltrack.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;

/**
 * Writes audit_logs rows. Pass ids only: never passwords, names, phone numbers or addresses.
 *
 * <ul>
 *   <li>{@link #record} is for actions that succeeded. It joins the caller's transaction, so if the
 *       action rolls back, its audit row rolls back too and the log never claims something that
 *       did not happen.</li>
 *   <li>{@link #recordRejected} is for attempts that are refused (access denied, a bad upload). The
 *       caller usually throws afterwards, which rolls its transaction back, so this row is written
 *       in its own transaction and survives. A failure to write it is logged, never thrown, so it
 *       cannot change what the user sees.</li>
 * </ul>
 */
@Service
public class AuditService {

    public static final String TARGET_PARCEL = "PARCEL";
    public static final String TARGET_USER = "USER";
    public static final int MAX_RECENT = 100;

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final AuditLogRepository logs;
    private final TransactionTemplate separateTransaction;

    public AuditService(AuditLogRepository logs, PlatformTransactionManager transactionManager) {
        this.logs = logs;
        this.separateTransaction = new TransactionTemplate(transactionManager);
        this.separateTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional
    public void record(Long userId, AuditEvent event, String targetType, Long targetId) {
        logs.save(new AuditLog(userId, event, targetType, targetId));
    }

    public void recordRejected(Long userId, AuditEvent event, String targetType, Long targetId) {
        try {
            separateTransaction.executeWithoutResult(
                    status -> logs.save(new AuditLog(userId, event, targetType, targetId)));
        } catch (RuntimeException e) {
            log.error("Could not write audit event {} for user {}", event, userId, e);
        }
    }

    /** Newest events first, at most {@link #MAX_RECENT}. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<AuditLog> recent(int limit) {
        int size = Math.max(1, Math.min(limit, MAX_RECENT));
        return logs.findAllByOrderByCreatedAtDescIdDesc(PageRequest.of(0, size));
    }
}
