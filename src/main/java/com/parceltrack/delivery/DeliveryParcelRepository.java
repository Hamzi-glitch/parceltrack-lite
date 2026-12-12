package com.parceltrack.delivery;

import com.parceltrack.parcel.Parcel;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * M3's read/update view of M2's {@link Parcel} entity. Kept in the delivery package so M3 does
 * not have to change M2's ParcelRepository. Only {@link JpaParcelGateway} should use it.
 * Every value is a bound parameter; nothing is concatenated into a query.
 */
interface DeliveryParcelRepository extends Repository<Parcel, Long> {

    Optional<Parcel> findById(Long id);

    /** SELECT ... FOR UPDATE: holds the row until the caller's transaction ends. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Parcel p where p.id = :id")
    Optional<Parcel> findByIdForUpdate(@Param("id") Long id);

    List<Parcel> findByIdIn(Collection<Long> ids);

    List<Parcel> findByCurrentStatusNotOrderByCreatedAtDescIdDesc(DeliveryStatus status);

    /** Only rows that exist come back; statuses with no parcels are simply missing. */
    @Query("select p.currentStatus as status, count(p) as total from Parcel p group by p.currentStatus")
    List<StatusCount> countGroupedByStatus();

    /**
     * Sets the status without loading the entity. flushAutomatically writes any pending inserts
     * from the same transaction first, so the order of SQL statements matches the code.
     */
    @Modifying(flushAutomatically = true)
    @Query("update Parcel p set p.currentStatus = :status where p.id = :id")
    int updateStatus(@Param("id") Long id, @Param("status") DeliveryStatus status);

    interface StatusCount {
        DeliveryStatus getStatus();

        long getTotal();
    }
}
