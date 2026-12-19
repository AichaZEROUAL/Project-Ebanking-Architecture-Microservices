package org.aichazeroual.creditservice.telegram;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TelegramLinkRepository extends JpaRepository<TelegramLink, Long> {
    Optional<TelegramLink> findByTelegramUserId(Long telegramUserId);

    Optional<TelegramLink> findByRequesterId(String requesterId);
}
