package org.aichazeroual.creditservice.telegram;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;

public interface TelegramLinkCodeRepository extends JpaRepository<TelegramLinkCode, Long> {
    List<TelegramLinkCode> findByCodeAndUsedAtIsNull(String code);

    List<TelegramLinkCode> findByRequesterIdAndUsedAtIsNull(String requesterId);

    @Modifying
    @Query("delete from TelegramLinkCode c where c.expiresAt < :before")
    int deleteExpiredBefore(@Param("before") Instant before);
}
