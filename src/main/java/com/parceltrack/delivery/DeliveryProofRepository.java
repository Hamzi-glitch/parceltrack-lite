package com.parceltrack.delivery;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface DeliveryProofRepository extends JpaRepository<DeliveryProof, Long> {

    Optional<DeliveryProof> findByParcelId(Long parcelId);

    boolean existsByParcelId(Long parcelId);

    /** Newest proofs first, for the Admin dashboard. */
    List<DeliveryProof> findTop20ByOrderByUploadedAtDescIdDesc();
}
