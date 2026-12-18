package com.parceltrack.delivery;

import com.parceltrack.audit.AuditEvent;
import com.parceltrack.audit.AuditLog;
import com.parceltrack.audit.AuditService;
import com.parceltrack.delivery.ParcelGateway.ParcelSummary;
import com.parceltrack.user.Role;
import com.parceltrack.user.User;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Rider delivery work and Admin dashboard data. Every Rider operation checks, in this
 * service, that the parcel is CURRENTLY assigned to that Rider. If not, the Rider gets the
 * same generic "not found" as for a parcel that does not exist.
 */
@Service
public class DeliveryService {

    private static final Logger log = LoggerFactory.getLogger(DeliveryService.class);

    public record AssignedParcel(ParcelSummary parcel, LocalDateTime assignedAt) {
    }

    public record HistoryEntry(DeliveryStatus status, LocalDateTime changedAt, String changedBy, String remarks) {
    }

    public record ParcelDetail(ParcelSummary parcel,
                               List<HistoryEntry> history,
                               Set<DeliveryStatus> allowedNextStatuses,
                               boolean hasProof,
                               boolean canUploadProof) {
        /** True when Delivered is one of the next steps, so the page offers the photo field. */
        public boolean canMarkDelivered() {
            return allowedNextStatuses.contains(DeliveryStatus.DELIVERED);
        }
    }

    public record ProofFile(Path path, String contentType) {
    }

    /** One audit event as the Admin dashboard shows it. target is a tracking number, or empty. */
    public record ActivityEntry(LocalDateTime at, String userName, String event, String target) {
    }

    /** One uploaded proof as the Admin dashboard lists it. No recipient data. */
    public record ProofEntry(Long parcelId, String trackingNumber, String riderName, LocalDateTime uploadedAt) {
    }

    static final int RECENT_ACTIVITY = 20;

    private final ParcelGateway parcels;
    private final ParcelAssignmentRepository assignments;
    private final DeliveryHistoryRepository history;
    private final DeliveryProofRepository proofs;
    private final FileStorageService fileStorage;
    private final CurrentUsers currentUsers;
    private final AuditService audit;

    public DeliveryService(ParcelGateway parcels,
                           ParcelAssignmentRepository assignments,
                           DeliveryHistoryRepository history,
                           DeliveryProofRepository proofs,
                           FileStorageService fileStorage,
                           CurrentUsers currentUsers,
                           AuditService audit) {
        this.parcels = parcels;
        this.assignments = assignments;
        this.history = history;
        this.proofs = proofs;
        this.fileStorage = fileStorage;
        this.currentUsers = currentUsers;
        this.audit = audit;
    }

    // ---------------------------------------------------------------- Rider

    @PreAuthorize("hasRole('RIDER')")
    @Transactional(readOnly = true)
    public List<AssignedParcel> listAssignedParcels(String riderEmail) {
        User rider = currentUsers.require(riderEmail, Role.RIDER);
        List<ParcelAssignment> mine = assignments.findCurrentByRiderId(rider.getId());
        Map<Long, ParcelSummary> byId = parcels.findByIds(mine.stream().map(ParcelAssignment::getParcelId).toList())
                .stream().collect(Collectors.toMap(ParcelSummary::id, Function.identity()));
        return mine.stream()
                .filter(a -> byId.containsKey(a.getParcelId()))
                .map(a -> new AssignedParcel(byId.get(a.getParcelId()), a.getAssignedAt()))
                .toList();
    }

    @PreAuthorize("hasRole('RIDER')")
    @Transactional(readOnly = true)
    public ParcelDetail getAssignedParcel(Long parcelId, String riderEmail) {
        User rider = currentUsers.require(riderEmail, Role.RIDER);
        ParcelSummary parcel = requireAssignedParcel(parcelId, rider);
        boolean hasProof = proofs.existsByParcelId(parcelId);
        return new ParcelDetail(parcel, historyOf(parcelId), parcel.status().riderTransitions(),
                hasProof, !hasProof && parcel.status() == DeliveryStatus.DELIVERED);
    }

    /**
     * Changes the parcel's status and writes the history row in ONE transaction: if either
     * fails, both are rolled back, so status and history can never disagree.
     *
     * Delivered needs a proof-of-delivery photo in the same request: the photo, the status and
     * the history row are saved together or not at all. Until the Rider submits, the photo is only
     * in their browser and can be removed; once saved it cannot be replaced.
     */
    @PreAuthorize("hasRole('RIDER')")
    // READ_COMMITTED: after waiting for the parcel lock, the assignment and status reads must see
    // what the other transaction committed, not a snapshot from before the wait.
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public DeliveryStatus updateStatus(Long parcelId, String requestedStatus, String remarks,
                                       MultipartFile photo, String riderEmail) {
        User rider = currentUsers.require(riderEmail, Role.RIDER);
        if (parcelId != null) {
            // One change at a time per parcel: a double click or two tabs must not both pass the
            // status check below on the old status.
            parcels.lockForUpdate(parcelId);
        }
        ParcelSummary parcel = requireAssignedParcel(parcelId, rider);

        DeliveryStatus next = DeliveryStatus.parse(requestedStatus)
                .orElseThrow(() -> new DeliveryRuleException("Invalid status value."));
        if (!parcel.status().canRiderMoveTo(next)) {
            throw new DeliveryRuleException("A parcel that is " + parcel.status().getLabel()
                    + " cannot be changed to " + next.getLabel() + ".");
        }
        String cleanRemarks = cleanRemarks(remarks);
        if (next == DeliveryStatus.FAILED && cleanRemarks == null) {
            throw new DeliveryRuleException("Please give a reason when a delivery fails.");
        }
        // A photo sent with any other status is ignored and never stored.
        boolean hasPhoto = photo != null && !photo.isEmpty();

        String storedFilename = null;
        if (next == DeliveryStatus.DELIVERED) {
            if (!hasPhoto) {
                throw new DeliveryRuleException("Please attach a proof-of-delivery photo to mark the parcel Delivered.");
            }
            if (proofs.existsByParcelId(parcelId)) {
                throw new DeliveryRuleException("A proof-of-delivery photo has already been uploaded.");
            }
            storedFilename = storeProofOrAuditRejection(photo, parcelId, rider);
        }

        parcels.updateStatus(parcelId, next);
        history.save(new DeliveryHistory(parcelId, next, rider.getId(), cleanRemarks));
        if (storedFilename != null) {
            try {
                proofs.saveAndFlush(new DeliveryProof(parcelId, rider.getId(), storedFilename));
            } catch (DataIntegrityViolationException e) {
                throw new DeliveryRuleException("A proof-of-delivery photo has already been uploaded.");
            }
        }
        audit.record(rider.getId(), AuditEvent.DELIVERY_STATUS_CHANGED, AuditService.TARGET_PARCEL, parcelId);
        if (storedFilename != null) {
            audit.record(rider.getId(), AuditEvent.PROOF_UPLOADED, AuditService.TARGET_PARCEL, parcelId);
        }

        // IDs only: never log recipient names, phones or addresses.
        log.info("Parcel {} status {} -> {} by rider {}", parcelId, parcel.status(), next, rider.getId());
        return next;
    }

    /**
     * Saves the photo file and arranges for it to be deleted again if this transaction does not
     * commit, so a failed delivery update never leaves an orphan file behind.
     * A refused file (wrong type, too large, not a real image) is audited as a possible attack;
     * the audit row is written after this transaction ends because the parcel row is locked.
     */
    private String storeProofOrAuditRejection(MultipartFile photo, Long parcelId, User rider) {
        String storedFilename;
        try {
            storedFilename = fileStorage.storeProofPhoto(photo);
        } catch (DeliveryRuleException e) {
            audit.recordRejectedAfterTransaction(rider.getId(), AuditEvent.PROOF_UPLOAD_REJECTED,
                    AuditService.TARGET_PARCEL, parcelId);
            throw e;
        }
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status != STATUS_COMMITTED) {
                        fileStorage.deleteQuietly(storedFilename);
                    }
                }
            });
        }
        return storedFilename;
    }

    /**
     * One JPG/PNG proof per parcel, for a parcel already Delivered without one. New deliveries
     * attach the photo in {@link #updateStatus}; this only covers parcels delivered before that.
     */
    @PreAuthorize("hasRole('RIDER')")
    @Transactional
    public void uploadProof(Long parcelId, MultipartFile photo, String riderEmail) {
        User rider = currentUsers.require(riderEmail, Role.RIDER);
        ParcelSummary parcel = requireAssignedParcel(parcelId, rider);
        if (parcel.status() != DeliveryStatus.DELIVERED) {
            throw new DeliveryRuleException("Mark the parcel as Delivered before uploading proof.");
        }
        if (proofs.existsByParcelId(parcelId)) {
            throw new DeliveryRuleException("A proof-of-delivery photo has already been uploaded.");
        }

        String storedFilename;
        try {
            storedFilename = fileStorage.storeProofPhoto(photo);
        } catch (DeliveryRuleException e) {
            // Wrong type, too large, not a real image...: worth recording as a possible attack.
            audit.recordRejected(rider.getId(), AuditEvent.PROOF_UPLOAD_REJECTED, AuditService.TARGET_PARCEL,
                    parcelId);
            throw e;
        }
        try {
            proofs.saveAndFlush(new DeliveryProof(parcelId, rider.getId(), storedFilename));
        } catch (DataIntegrityViolationException e) {
            fileStorage.deleteQuietly(storedFilename);
            throw new DeliveryRuleException("A proof-of-delivery photo has already been uploaded.");
        } catch (RuntimeException e) {
            // Database failed after the file was written: remove the file so nothing is left half-done.
            fileStorage.deleteQuietly(storedFilename);
            throw e;
        }
        audit.record(rider.getId(), AuditEvent.PROOF_UPLOADED, AuditService.TARGET_PARCEL, parcelId);
        log.info("Proof uploaded for parcel {} by rider {}", parcelId, rider.getId());
    }

    /** Admins may view any proof; Riders only proofs of parcels currently assigned to them. */
    @PreAuthorize("hasAnyRole('RIDER', 'ADMIN')")
    @Transactional
    public ProofFile loadProof(Long parcelId, String email) {
        User user = currentUsers.require(email, Role.RIDER, Role.ADMIN);
        if (user.getRole() == Role.RIDER) {
            requireAssignedParcel(parcelId, user);
        }
        DeliveryProof proof = proofs.findByParcelId(parcelId).orElseThrow(ParcelNotFoundException::new);
        Path path = fileStorage.resolveStored(proof.getStoredFilename());
        audit.record(user.getId(), AuditEvent.PROOF_VIEWED, AuditService.TARGET_PARCEL, parcelId);
        return new ProofFile(path, fileStorage.contentTypeOf(proof.getStoredFilename()));
    }

    // ---------------------------------------------------------------- Admin dashboard

    /** Parcel counts per status, counted from the parcels table. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public Map<DeliveryStatus, Long> statusCounts(String adminEmail) {
        currentUsers.require(adminEmail, Role.ADMIN);
        return parcels.countByStatus();
    }

    /**
     * The newest audit events from every module, with user names and tracking numbers filled in.
     * Shows no recipient data.
     */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<ActivityEntry> recentActivity(String adminEmail) {
        currentUsers.require(adminEmail, Role.ADMIN);
        List<AuditLog> events = audit.recent(RECENT_ACTIVITY);
        Map<Long, String> names = currentUsers.namesById(
                events.stream().map(AuditLog::getUserId).filter(Objects::nonNull).distinct().toList());
        Map<Long, String> trackingNumbers = parcels.findByIds(events.stream()
                        .filter(e -> AuditService.TARGET_PARCEL.equals(e.getTargetType()))
                        .map(AuditLog::getTargetId).filter(Objects::nonNull).distinct().toList())
                .stream().collect(Collectors.toMap(ParcelSummary::id, ParcelSummary::trackingNumber));
        return events.stream().map(e -> new ActivityEntry(
                e.getCreatedAt(),
                e.getUserId() == null ? "Unknown user" : names.getOrDefault(e.getUserId(), "Unknown user"),
                e.getEventType().getLabel(),
                describeTarget(e, trackingNumbers))).toList();
    }

    /** The newest proof-of-delivery photos (at most 20), so the Admin can open each one. */
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional(readOnly = true)
    public List<ProofEntry> recentProofs(String adminEmail) {
        currentUsers.require(adminEmail, Role.ADMIN);
        List<DeliveryProof> recent = proofs.findTop20ByOrderByUploadedAtDescIdDesc();
        if (recent.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = currentUsers.namesById(
                recent.stream().map(DeliveryProof::getUploadedBy).distinct().toList());
        Map<Long, String> trackingNumbers = parcels.findByIds(
                        recent.stream().map(DeliveryProof::getParcelId).toList())
                .stream().collect(Collectors.toMap(ParcelSummary::id, ParcelSummary::trackingNumber));
        return recent.stream().map(p -> new ProofEntry(
                p.getParcelId(),
                trackingNumbers.getOrDefault(p.getParcelId(), "Parcel #" + p.getParcelId()),
                names.getOrDefault(p.getUploadedBy(), "Unknown user"),
                p.getUploadedAt())).toList();
    }

    private static String describeTarget(AuditLog event, Map<Long, String> trackingNumbers) {
        if (event.getTargetId() == null) {
            return "";
        }
        if (AuditService.TARGET_PARCEL.equals(event.getTargetType())) {
            // A denied attempt may name a parcel id that does not exist.
            return trackingNumbers.getOrDefault(event.getTargetId(), "Parcel #" + event.getTargetId());
        }
        return event.getTargetType() + " #" + event.getTargetId();
    }

    // ---------------------------------------------------------------- helpers

    private ParcelSummary requireAssignedParcel(Long parcelId, User rider) {
        if (parcelId == null) {
            throw new ParcelNotFoundException();
        }
        boolean assignedToRider = assignments.findFirstByParcelIdOrderByIdDesc(parcelId)
                .map(a -> a.getRiderId().equals(rider.getId()))
                .orElse(false);
        if (!assignedToRider) {
            // Possible IDOR attempt: record it, then answer exactly as for a missing parcel.
            audit.recordRejected(rider.getId(), AuditEvent.PARCEL_ACCESS_DENIED, AuditService.TARGET_PARCEL, parcelId);
            throw new ParcelNotFoundException();
        }
        return parcels.findById(parcelId).orElseThrow(ParcelNotFoundException::new);
    }

    private List<HistoryEntry> historyOf(Long parcelId) {
        List<DeliveryHistory> rows = history.findByParcelIdOrderByChangedAtAscIdAsc(parcelId);
        Map<Long, String> names = currentUsers.namesById(rows.stream().map(DeliveryHistory::getChangedBy).toList());
        return rows.stream()
                .sorted(Comparator.comparing(DeliveryHistory::getChangedAt).thenComparing(DeliveryHistory::getId))
                .map(h -> new HistoryEntry(h.getStatus(), h.getChangedAt(),
                        names.getOrDefault(h.getChangedBy(), "Unknown user"), h.getRemarks()))
                .toList();
    }

    static String cleanRemarks(String remarks) {
        if (remarks == null || remarks.isBlank()) {
            return null;
        }
        String trimmed = remarks.trim();
        if (trimmed.length() > DeliveryHistory.MAX_REMARKS) {
            throw new DeliveryRuleException("Remarks must be " + DeliveryHistory.MAX_REMARKS
                    + " characters or fewer.");
        }
        return trimmed;
    }
}
