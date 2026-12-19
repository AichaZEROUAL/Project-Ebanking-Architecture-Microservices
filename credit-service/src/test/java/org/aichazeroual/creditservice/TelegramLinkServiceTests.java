package org.aichazeroual.creditservice;

import org.aichazeroual.creditservice.service.Requester;
import org.aichazeroual.creditservice.telegram.LinkAttemptLimiter;
import org.aichazeroual.creditservice.telegram.LinkResult;
import org.aichazeroual.creditservice.telegram.TelegramLinkCode;
import org.aichazeroual.creditservice.telegram.TelegramLinkCodeRepository;
import org.aichazeroual.creditservice.telegram.TelegramLinkRepository;
import org.aichazeroual.creditservice.telegram.TelegramLinkService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.context.ActiveProfiles;

import java.time.Clock;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The rules of the linking of a Telegram account: single use, expiry, newest link wins, limited tries. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:telegram-link-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@ActiveProfiles("test")
@Import(TelegramLinkServiceTests.ClockConfig.class)
class TelegramLinkServiceTests {

    @TestConfiguration
    static class ClockConfig {
        @Bean @Primary
        MutableClock testClock() {
            return new MutableClock();
        }
    }

    static final Requester ICHA = new Requester("sub-client1", "client1");
    static final Requester MOHAMED = new Requester("sub-client2", "client2");

    @Autowired TelegramLinkService service;
    @Autowired TelegramLinkCodeRepository codes;
    @Autowired TelegramLinkRepository links;
    @Autowired LinkAttemptLimiter limiter;
    @Autowired MutableClock clock;

    @BeforeEach
    void clean() {
        links.deleteAll();
        codes.deleteAll();
        for (long id = 1; id <= 10; id++) {
            limiter.clear(id);
        }
    }

    @Test
    void aCodeHasSixDigits_andIsValidTenMinutes() {
        TelegramLinkCode code = service.generateCode(ICHA);

        assertTrue(code.getCode().matches("\\d{6}"), code.getCode());
        assertEquals(Duration.ofMinutes(10), Duration.between(code.getCreatedAt(), code.getExpiresAt()));
        assertEquals("sub-client1", code.getRequesterId());
    }

    @Test
    void theCodeLinksTheTelegramAccountToTheCustomerWhoGeneratedIt() {
        String code = service.generateCode(ICHA).getCode();

        LinkResult result = service.link(1, code);

        assertTrue(result.linked());
        assertEquals("client1", result.username());
        assertEquals("sub-client1", service.findByTelegramUser(1).orElseThrow().getRequesterId());
        assertTrue(service.statusOf(ICHA).isPresent());
        assertFalse(service.statusOf(MOHAMED).isPresent());
    }

    @Test
    void aCodeWorksOnlyOnce() {
        String code = service.generateCode(ICHA).getCode();

        assertTrue(service.link(1, code).linked());
        LinkResult again = service.link(2, code);   // another Telegram account tries the same code

        assertFalse(again.linked());
        assertTrue(service.findByTelegramUser(2).isEmpty());
    }

    @Test
    void anExpiredCodeIsRefused() {
        String code = service.generateCode(ICHA).getCode();
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));

        LinkResult result = service.link(1, code);

        assertFalse(result.linked());
        assertTrue(result.message().contains("invalide ou expiré"));
        assertTrue(service.findByTelegramUser(1).isEmpty());
    }

    @Test
    void aCodeStillWorksJustBeforeItExpires() {
        String code = service.generateCode(ICHA).getCode();
        clock.advance(Duration.ofMinutes(9).plusSeconds(59));

        assertTrue(service.link(1, code).linked());
    }

    @Test
    void aNewCodeCancelsThePreviousOneOfTheSameCustomer() {
        String first = service.generateCode(ICHA).getCode();
        String second = service.generateCode(ICHA).getCode();
        assertNotEquals(first, second);

        assertFalse(service.link(1, first).linked());
        assertTrue(service.link(1, second).linked());
    }

    @Test
    void wrongOrMalformedCodesAreRefused() {
        service.generateCode(ICHA);

        for (String bad : new String[]{"000000x", "12345", "1234567", "abcdef", "", "  ", null}) {
            LinkResult result = service.link(1, bad);
            assertFalse(result.linked(), String.valueOf(bad));
            assertNull(result.username());
        }
        assertTrue(links.findAll().isEmpty());
    }

    @Test
    void theCodeOfOneCustomerNeverLinksToAnother() {
        String code = service.generateCode(MOHAMED).getCode();

        service.link(5, code);

        assertEquals("sub-client2", service.findByTelegramUser(5).orElseThrow().getRequesterId());
        assertTrue(service.statusOf(ICHA).isEmpty());
    }

    @Test
    void theNewestLinkWins_forTheTelegramAccountAndForTheCustomer() {
        service.link(1, service.generateCode(ICHA).getCode());
        // the same Telegram account now proves it belongs to another customer: it moves
        service.link(1, service.generateCode(MOHAMED).getCode());
        assertEquals("sub-client2", service.findByTelegramUser(1).orElseThrow().getRequesterId());
        assertTrue(service.statusOf(ICHA).isEmpty());

        // a customer links a new Telegram account: the old one is released
        service.link(2, service.generateCode(MOHAMED).getCode());
        assertTrue(service.findByTelegramUser(1).isEmpty());
        assertEquals("sub-client2", service.findByTelegramUser(2).orElseThrow().getRequesterId());
        assertEquals(1, links.count());
    }

    @Test
    void unlinkingRemovesTheLink_andTheUnusedCodes() {
        service.link(1, service.generateCode(ICHA).getCode());
        String pending = service.generateCode(ICHA).getCode();

        service.unlink(ICHA);

        assertTrue(service.findByTelegramUser(1).isEmpty());
        assertFalse(service.link(2, pending).linked());
    }

    @Test
    void afterFiveWrongCodes_theTelegramAccountIsBlocked_evenWithTheRightCode() {
        String right = service.generateCode(ICHA).getCode();
        String wrong = right.equals("000000") ? "000001" : "000000";

        for (int i = 0; i < 5; i++) {
            assertFalse(service.link(1, wrong).linked());
        }
        LinkResult blocked = service.link(1, right);

        assertFalse(blocked.linked());
        assertTrue(blocked.message().contains("Trop de codes erronés"), blocked.message());
        assertTrue(service.findByTelegramUser(1).isEmpty());
        // other Telegram accounts are not concerned
        assertTrue(service.link(2, right).linked());
    }

    @Test
    void theBlockEnds_afterTheWindow() {
        String right = service.generateCode(ICHA).getCode();
        String wrong = right.equals("000000") ? "000001" : "000000";
        for (int i = 0; i < 5; i++) {
            service.link(1, wrong);
        }
        clock.advance(Duration.ofMinutes(10).plusSeconds(1));
        String fresh = service.generateCode(ICHA).getCode();   // the first code expired meanwhile

        assertTrue(service.link(1, fresh).linked());
    }

    @Test
    void codesAreRandom() {
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < 20; i++) {
            seen.add(service.generateCode(new Requester("sub-" + i, "user" + i)).getCode());
        }
        assertTrue(seen.size() >= 19, "20 customers must get (almost always) different codes: " + seen.size());
    }
}
