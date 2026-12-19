package org.aichazeroual.aiagent.credit;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;

/**
 * The access token of the bot: Keycloak "client credentials" grant for the client "ebank-bot", whose service account
 * has the role BOT. The token is kept until shortly before it expires. The secret comes from the git-ignored
 * {@code .env} file and is never logged.
 */
@Component
public class BotTokenProvider {
    private static final Duration SAFETY_MARGIN = Duration.ofSeconds(30);

    private final RestClient http = RestClient.create();
    private final Clock clock;
    private final String tokenUrl;
    private final String clientId;
    private final String clientSecret;

    private String token;
    private Instant validUntil = Instant.MIN;

    public BotTokenProvider(Clock clock,
                            @Value("${keycloak.token-url}") String tokenUrl,
                            @Value("${keycloak.bot.client-id}") String clientId,
                            @Value("${EBANK_BOT_CLIENT_SECRET:}") String clientSecret) {
        this.clock = clock;
        this.tokenUrl = tokenUrl;
        this.clientId = clientId;
        this.clientSecret = clientSecret.trim();
    }

    /** A valid access token (renewed when needed). */
    public synchronized String token() {
        if (token == null || !clock.instant().isBefore(validUntil)) {
            fetch();
        }
        return token;
    }

    @SuppressWarnings("unchecked")
    private void fetch() {
        if (clientSecret.isEmpty()) {
            throw new IllegalStateException("EBANK_BOT_CLIENT_SECRET is not set: copy .env.example to .env at the root of the project");
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);
        Map<String, Object> response = http.post().uri(tokenUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(form)
                .retrieve()
                .body(Map.class);
        if (response == null || !(response.get("access_token") instanceof String accessToken)) {
            throw new IllegalStateException("Keycloak did not return an access token");
        }
        long seconds = response.get("expires_in") instanceof Number n ? n.longValue() : 60;
        this.token = accessToken;
        this.validUntil = clock.instant().plusSeconds(seconds).minus(SAFETY_MARGIN);
    }
}
