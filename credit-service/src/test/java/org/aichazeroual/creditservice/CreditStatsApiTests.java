package org.aichazeroual.creditservice;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.domain.CreditStatus;
import org.aichazeroual.creditservice.repository.CreditRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The dashboard figures, computed on requests whose filing and decision times are chosen by the test. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:credit-stats-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
@org.springframework.test.context.ActiveProfiles("test")
class CreditStatsApiTests {
    static final ZoneId ZONE = ZoneId.of("GMT");   // app.time-zone
    static final LocalDate DAY1 = LocalDate.of(2026, 12, 1);
    static final LocalDate DAY2 = LocalDate.of(2026, 12, 2);
    static final LocalDate DAY3 = LocalDate.of(2026, 12, 3);

    @Autowired MockMvc mvc;
    @Autowired CreditRequestRepository repository;

    static RequestPostProcessor advisor() {
        return jwt().jwt(j -> j.subject("sub-advisor1").claim("preferred_username", "advisor1"))
                .authorities(new SimpleGrantedAuthority("ROLE_ADVISOR"));
    }

    static RequestPostProcessor client() {
        return jwt().jwt(j -> j.subject("sub-client1").claim("preferred_username", "client1"))
                .authorities(new SimpleGrantedAuthority("ROLE_CLIENT"));
    }

    static Instant at(LocalDate day, int hour) {
        return day.atStartOfDay(ZONE).plusHours(hour).toInstant();
    }

    int counter;

    /** Saves a request filed on {@code day} at 10:00; decided after {@code decidedAfter} when it is not null. */
    void save(LocalDate day, Channel channel, CreditStatus decision, Duration decidedAfter) {
        CreditRequest r = new CreditRequest("CR-TEST000" + (++counter), "sub-client1", "client1",
                new BigDecimal("1000"), 12, channel, at(day, 10));
        if (decision != null) {
            r.decide(decision, "reason", "advisor1", at(day, 10).plus(decidedAfter));
        }
        repository.save(r);
    }

    @BeforeEach
    void cleanDatabase() {
        repository.deleteAll();
        counter = 0;
    }

    @Test
    void noRequest_everythingIsZero_andThereIsNoAverageDelay() throws Exception {
        mvc.perform(get("/credit-requests/stats").with(advisor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.pending").value(0))
                .andExpect(jsonPath("$.accepted").value(0))
                .andExpect(jsonPath("$.refused").value(0))
                .andExpect(jsonPath("$.averageDecisionDelaySeconds").doesNotExist())
                .andExpect(jsonPath("$.byChannel.ANGULAR").value(0))
                .andExpect(jsonPath("$.byChannel.TELEGRAM").value(0));
    }

    @Test
    void countsByStatus_andAverageDelayOfTheDecidedRequestsOnly() throws Exception {
        save(DAY1, Channel.ANGULAR, CreditStatus.ACCEPTED, Duration.ofHours(1));   // delay 1 h
        save(DAY1, Channel.TELEGRAM, CreditStatus.REFUSED, Duration.ofHours(3));   // delay 3 h
        save(DAY2, Channel.ANGULAR, null, null);                                   // pending: no delay
        save(DAY2, Channel.TELEGRAM, null, null);                                  // pending: no delay

        mvc.perform(get("/credit-requests/stats").with(advisor()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(4))
                .andExpect(jsonPath("$.pending").value(2))
                .andExpect(jsonPath("$.accepted").value(1))
                .andExpect(jsonPath("$.refused").value(1))
                // (1 h + 3 h) / 2 decided requests = 2 h = 7200 s: the pending ones are not counted
                .andExpect(jsonPath("$.averageDecisionDelaySeconds").value(7200));
    }

    @Test
    void bothChannelsFeedTheSameIndicators() throws Exception {
        save(DAY1, Channel.ANGULAR, CreditStatus.ACCEPTED, Duration.ofMinutes(30));
        save(DAY1, Channel.TELEGRAM, CreditStatus.ACCEPTED, Duration.ofMinutes(90));
        save(DAY1, Channel.TELEGRAM, null, null);

        mvc.perform(get("/credit-requests/stats").with(advisor()))
                .andExpect(jsonPath("$.total").value(3))
                .andExpect(jsonPath("$.accepted").value(2))
                .andExpect(jsonPath("$.pending").value(1))
                .andExpect(jsonPath("$.byChannel.ANGULAR").value(1))
                .andExpect(jsonPath("$.byChannel.TELEGRAM").value(2))
                // (30 min + 90 min) / 2 = 60 min, whatever the channel
                .andExpect(jsonPath("$.averageDecisionDelaySeconds").value(3600));
    }

    @Test
    void thePeriodFiltersOnTheFilingDate_bothDatesIncluded() throws Exception {
        save(DAY1, Channel.ANGULAR, CreditStatus.ACCEPTED, Duration.ofHours(1));
        save(DAY2, Channel.ANGULAR, CreditStatus.REFUSED, Duration.ofHours(5));
        save(DAY3, Channel.TELEGRAM, null, null);

        // only the second day
        mvc.perform(get("/credit-requests/stats").param("from", "2026-12-02").param("to", "2026-12-02").with(advisor()))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.refused").value(1))
                .andExpect(jsonPath("$.accepted").value(0))
                .andExpect(jsonPath("$.averageDecisionDelaySeconds").value(18000));
        // from the second day on
        mvc.perform(get("/credit-requests/stats").param("from", "2026-12-02").with(advisor()))
                .andExpect(jsonPath("$.total").value(2))
                .andExpect(jsonPath("$.pending").value(1));
        // up to the first day
        mvc.perform(get("/credit-requests/stats").param("to", "2026-12-01").with(advisor()))
                .andExpect(jsonPath("$.total").value(1))
                .andExpect(jsonPath("$.accepted").value(1))
                .andExpect(jsonPath("$.averageDecisionDelaySeconds").value(3600));
        // a period without any request
        mvc.perform(get("/credit-requests/stats").param("from", "2027-01-01").param("to", "2027-01-31").with(advisor()))
                .andExpect(jsonPath("$.total").value(0))
                .andExpect(jsonPath("$.averageDecisionDelaySeconds").doesNotExist());
    }

    @Test
    void aRequestFiledOnTheLastDayOfThePeriodIsIncluded() throws Exception {
        // filed at 23:30 on DAY3: still inside a period ending on DAY3
        repository.save(new CreditRequest("CR-LATE0001", "sub-client1", "client1", new BigDecimal("500"), 6,
                Channel.ANGULAR, DAY3.atStartOfDay(ZONE).plusHours(23).plusMinutes(30).toInstant()));

        mvc.perform(get("/credit-requests/stats").param("from", "2026-12-03").param("to", "2026-12-03").with(advisor()))
                .andExpect(jsonPath("$.total").value(1));
        mvc.perform(get("/credit-requests/stats").param("from", "2026-12-04").with(advisor()))
                .andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void aWrongPeriodIsRejected_is400() throws Exception {
        mvc.perform(get("/credit-requests/stats").param("from", "2026-12-05").param("to", "2026-12-01").with(advisor()))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/credit-requests/stats").param("from", "not-a-date").with(advisor()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theDashboardIsReservedToTheAdvisor() throws Exception {
        mvc.perform(get("/credit-requests/stats")).andExpect(status().isUnauthorized());
        mvc.perform(get("/credit-requests/stats").with(client())).andExpect(status().isForbidden());
    }
}
