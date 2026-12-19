package org.aichazeroual.creditservice.repository;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.domain.CreditStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public interface CreditRequestRepository extends JpaRepository<CreditRequest, Long> {
    Optional<CreditRequest> findByReference(String reference);

    boolean existsByReference(String reference);

    Optional<CreditRequest> findByIdempotencyKey(String idempotencyKey);

    List<CreditRequest> findByRequesterIdOrderBySubmittedAtDesc(String requesterId);

    List<CreditRequest> findAllByOrderBySubmittedAtDesc();

    List<CreditRequest> findByStatusOrderBySubmittedAtDesc(CreditStatus status);

    // ---- statistics: the period applies to the filing date, start included, end excluded ----

    record StatusCount(CreditStatus status, long count) {
    }

    record ChannelCount(Channel channel, long count) {
    }

    record DecisionTimes(Instant submittedAt, Instant decidedAt) {
    }

    @Query("""
            select new org.aichazeroual.creditservice.repository.CreditRequestRepository$StatusCount(r.status, count(r))
            from CreditRequest r
            where r.submittedAt >= :start and r.submittedAt < :end
            group by r.status""")
    List<StatusCount> countByStatus(@Param("start") Instant start, @Param("end") Instant end);

    @Query("""
            select new org.aichazeroual.creditservice.repository.CreditRequestRepository$ChannelCount(r.channel, count(r))
            from CreditRequest r
            where r.submittedAt >= :start and r.submittedAt < :end
            group by r.channel""")
    List<ChannelCount> countByChannel(@Param("start") Instant start, @Param("end") Instant end);

    /** Filing and decision times of the requests already decided (pending requests have no delay). */
    @Query("""
            select new org.aichazeroual.creditservice.repository.CreditRequestRepository$DecisionTimes(r.submittedAt, r.decidedAt)
            from CreditRequest r
            where r.submittedAt >= :start and r.submittedAt < :end and r.decidedAt is not null""")
    List<DecisionTimes> decisionTimes(@Param("start") Instant start, @Param("end") Instant end);
}
