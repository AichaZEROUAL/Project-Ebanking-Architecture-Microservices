package org.aichazeroual.creditservice.telegram;

import java.time.Instant;

/** JSON answers of the Angular-facing API. */
public final class TelegramLinkResponses {
    private TelegramLinkResponses() {
    }

    public record CodeResponse(String code, Instant expiresAt) {
    }

    public record StatusResponse(boolean linked, Instant linkedAt) {
    }
}
