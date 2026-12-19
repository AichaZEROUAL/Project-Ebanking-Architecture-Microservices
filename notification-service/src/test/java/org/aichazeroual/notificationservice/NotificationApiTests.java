package org.aichazeroual.notificationservice;

import org.aichazeroual.notificationservice.kafka.CreditDecisionListener;
import org.aichazeroual.notificationservice.repository.NotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What the customer sees, and who may see it (tokens are simulated, the security filter chain is the real one). */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:notif-api-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class NotificationApiTests {

    @Autowired MockMvc mvc;
    @Autowired CreditDecisionListener listener;
    @Autowired NotificationRepository notifications;

    static RequestPostProcessor client1() { return user("sub-client1", "client1", "ROLE_CLIENT"); }
    static RequestPostProcessor client2() { return user("sub-client2", "client2", "ROLE_CLIENT"); }
    static RequestPostProcessor advisor() { return user("sub-advisor1", "advisor1", "ROLE_ADVISOR"); }
    static RequestPostProcessor bot() { return user("sub-bot", "service-account-ebank-bot", "ROLE_BOT"); }

    static RequestPostProcessor user(String subject, String username, String role) {
        return jwt().jwt(j -> j.subject(subject).claim("preferred_username", username))
                .authorities(new SimpleGrantedAuthority(role));
    }

    @BeforeEach
    void clean() {
        notifications.deleteAll();
    }

    Long idOf(String eventId) {
        return notifications.findAll().stream().filter(n -> n.getEventId().equals(eventId)).findFirst().orElseThrow().getId();
    }

    @Test
    void aCustomerSeesItsOwnNotifications_newestFirst_withTheDecisionAndTheReason() throws Exception {
        listener.onDecision(EventSamples.decided("e1", "CR-FIRST001", "sub-client1", "ACCEPTED", "Sufficient income"));
        listener.onDecision(EventSamples.decided("e2", "CR-SECOND02", "sub-client1", "REFUSED", "Debt ratio too high"));
        listener.onDecision(EventSamples.decided("e3", "CR-OTHER003", "sub-client2", "ACCEPTED", "ok"));

        mvc.perform(get("/notifications/mine").with(client1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].reference").value("CR-SECOND02"))
                .andExpect(jsonPath("$[0].decision").value("REFUSED"))
                .andExpect(jsonPath("$[0].reason").value("Debt ratio too high"))
                .andExpect(jsonPath("$[0].read").value(false))
                .andExpect(jsonPath("$[1].reference").value("CR-FIRST001"))
                .andExpect(jsonPath("$[1].decision").value("ACCEPTED"))
                .andExpect(jsonPath("$[1].amount").value(25000.00))
                .andExpect(jsonPath("$[1].durationMonths").value(24));
        mvc.perform(get("/notifications/mine").with(client2()))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].reference").value("CR-OTHER003"));
    }

    @Test
    void aCustomerWithoutDecisionSeesNothing() throws Exception {
        mvc.perform(get("/notifications/mine").with(client1()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void replayingAnEventDoesNotAddAnotherNotificationToTheCustomerList() throws Exception {
        String event = EventSamples.decided("e1", "CR-FIRST001", "sub-client1", "ACCEPTED", "ok");
        listener.onDecision(event);
        listener.onDecision(event);

        mvc.perform(get("/notifications/mine").with(client1())).andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void noTokenIs401_andOnlyCustomersHaveNotifications() throws Exception {
        mvc.perform(get("/notifications/mine")).andExpect(status().isUnauthorized());
        mvc.perform(get("/notifications/mine").with(advisor())).andExpect(status().isForbidden());
        mvc.perform(get("/notifications/mine").with(bot())).andExpect(status().isForbidden());
        mvc.perform(get("/notifications")).andExpect(status().isUnauthorized());
        mvc.perform(get("/notifications").with(client1())).andExpect(status().isForbidden());   // no such listing of everyone's
    }

    @Test
    void unreadCount_andMarkingAsRead() throws Exception {
        listener.onDecision(EventSamples.decided("e1", "CR-FIRST001", "sub-client1", "ACCEPTED", "ok"));
        listener.onDecision(EventSamples.decided("e2", "CR-SECOND02", "sub-client1", "REFUSED", "no"));

        mvc.perform(get("/notifications/mine/unread-count").with(client1())).andExpect(jsonPath("$.unread").value(2));
        mvc.perform(post("/notifications/" + idOf("e1") + "/read").with(client1()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.read").value(true));
        mvc.perform(get("/notifications/mine/unread-count").with(client1())).andExpect(jsonPath("$.unread").value(1));
    }

    @Test
    void aCustomerCannotMarkAnotherCustomersNotificationAsRead_is403() throws Exception {
        listener.onDecision(EventSamples.decided("e1", "CR-FIRST001", "sub-client1", "ACCEPTED", "ok"));

        mvc.perform(post("/notifications/" + idOf("e1") + "/read").with(client2())).andExpect(status().isForbidden());
        mvc.perform(get("/notifications/mine/unread-count").with(client1())).andExpect(jsonPath("$.unread").value(1));
    }

    @Test
    void markingAnUnknownNotification_is404() throws Exception {
        mvc.perform(post("/notifications/999999/read").with(client1())).andExpect(status().isNotFound());
    }
}
