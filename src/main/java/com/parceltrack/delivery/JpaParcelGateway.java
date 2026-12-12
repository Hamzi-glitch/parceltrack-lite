package com.parceltrack.delivery;

import com.parceltrack.parcel.Parcel;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * {@link ParcelGateway} backed by M2's Parcel entity. Returns {@link ParcelSummary} records,
 * never the entity, so M3 pages cannot reach fields such as seller_id or weight by accident.
 */
@Component
class JpaParcelGateway implements ParcelGateway {

    private final DeliveryParcelRepository parcels;

    JpaParcelGateway(DeliveryParcelRepository parcels) {
        this.parcels = parcels;
    }

    @Override
    public Optional<ParcelSummary> findById(Long parcelId) {
        return parcels.findById(parcelId).map(JpaParcelGateway::toSummary);
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public Optional<ParcelSummary> lockForUpdate(Long parcelId) {
        return parcels.findByIdForUpdate(parcelId).map(JpaParcelGateway::toSummary);
    }

    @Override
    public List<ParcelSummary> findByIds(Collection<Long> parcelIds) {
        if (parcelIds.isEmpty()) {
            return List.of();
        }
        return parcels.findByIdIn(parcelIds).stream().map(JpaParcelGateway::toSummary).toList();
    }

    @Override
    public List<ParcelSummary> findAssignable() {
        return parcels.findByCurrentStatusNotOrderByCreatedAtDescIdDesc(DeliveryStatus.DELIVERED).stream()
                .map(JpaParcelGateway::toSummary)
                .toList();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateStatus(Long parcelId, DeliveryStatus status) {
        int updated = parcels.updateStatus(parcelId, status);
        if (updated != 1) {
            throw new IllegalStateException("Parcel status update affected " + updated + " rows");
        }
    }

    @Override
    public Map<DeliveryStatus, Long> countByStatus() {
        Map<DeliveryStatus, Long> counts = new EnumMap<>(DeliveryStatus.class);
        for (DeliveryStatus status : DeliveryStatus.values()) {
            counts.put(status, 0L);
        }
        for (DeliveryParcelRepository.StatusCount row : parcels.countGroupedByStatus()) {
            counts.put(row.getStatus(), row.getTotal());
        }
        return counts;
    }

    private static ParcelSummary toSummary(Parcel p) {
        return new ParcelSummary(p.getId(), p.getTrackingNumber(), p.getRecipientName(), p.getRecipientPhone(),
                p.getRecipientAddress(), p.getCurrentStatus());
    }
}
