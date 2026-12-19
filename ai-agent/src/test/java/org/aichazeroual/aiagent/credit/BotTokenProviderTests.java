package org.aichazeroual.aiagent.credit;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The token of the bot: Keycloak "client credentials" grant, kept until shortly before it expires. */
class BotTokenProviderTests {

    static class MovingClock extends Clock {
        Instant now = Instant.parse("2026-12-21T10:00:00Z");
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    HttpServer keycloak;
    String tokenUrl;
    final AtomicInteger requests = new AtomicInteger();
    final List<String> bodies = new ArrayList<>();
    volatile int status = 200;
    volatile int expiresIn = 300;
    MovingClock clock = new MovingClock();

    @BeforeEach
    void startFakeKeycloak() throws Exception {
        keycloak = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        keycloak.createContext("/token", exchange -> {
            int n = requests.incrementAndGet();
            bodies.add(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] body = (status == 200
                    ? "{\"access_token\":\"token-" + n + "\",\"expires_in\":" + expiresIn + ",\"token_type\":\"Bearer\"}"
                    : "{\"error\":\"unauthorized_client\"}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        keycloak.start();
        tokenUrl = "http://127.0.0.1:" + keycloak.getAddress().getPort() + "/token";
    }

    @AfterEach
    void stop() {
        keycloak.stop(0);
    }

    BotTokenProvider provider(String secret) {
        return new BotTokenProvider(clock, tokenUrl, "ebank-bot", secret);
    }

    @Test
    void asksKeycloakForTheTokenOfTheServiceAccount() {
        String token = provider("s3cret").token();

        assertEquals("token-1", token);
        String body = bodies.get(0);
        assertTrue(body.contains("grant_type=client_credentials"), body);
        assertTrue(body.contains("client_id=ebank-bot"), body);
        assertTrue(body.contains("client_secret=s3cret"), body);
    }

    @Test
    void keepsTheTokenWhileItIsValid() {
        var provider = provider("s3cret");

        assertEquals("token-1", provider.token());
        clock.now = clock.now.plus(Duration.ofSeconds(200));
        assertEquals("token-1", provider.token());
        assertEquals(1, requests.get());
    }

    @Test
    void asksAgainShortlyBeforeTheTokenExpires() {
        var provider = provider("s3cret");
        provider.token();

        clock.now = clock.now.plus(Duration.ofSeconds(280));   // 20 s left: inside the 30 s safety margin

        assertEquals("token-2", provider.token());
        assertEquals(2, requests.get());
    }

    @Test
    void failsClearlyWhenTheSecretIsMissing_withoutCallingKeycloak() {
        var error = assertThrows(IllegalStateException.class, () -> provider("   ").token());

        assertTrue(error.getMessage().contains("EBANK_BOT_CLIENT_SECRET"));
        assertEquals(0, requests.get());
    }

    @Test
    void failsWhenKeycloakRefusesTheClient_andDoesNotRevealTheSecret() {
        status = 401;

        var error = assertThrows(RuntimeException.class, () -> provider("very-secret-value").token());

        assertTrue(error.getMessage() == null || !error.getMessage().contains("very-secret-value"));
    }
}
