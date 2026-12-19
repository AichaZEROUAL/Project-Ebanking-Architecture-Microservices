package org.aichazeroual.creditservice.repository;

import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.domain.CreditStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface CreditRequestRepository extends JpaRepository<CreditRequest, Long> {
    Optional<CreditRequest> findByReference(String reference);

    boolean existsByReference(String reference);

    List<CreditRequest> findByRequesterIdOrderBySubmittedAtDesc(String requesterId);

    List<CreditRequest> findAllByOrderBySubmittedAtDesc();

    List<CreditRequest> findByStatusOrderBySubmittedAtDesc(CreditStatus status);
}
