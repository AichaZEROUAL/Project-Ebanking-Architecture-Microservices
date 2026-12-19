package org.aichazeroual.creditservice;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.aichazeroual.creditservice.repository.CreditRequestRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.test.web.servlet.MvcResult;

import java.util.Map;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The rules of the credit requests, checked through the real security filter chain (tokens are simulated). */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:credit-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
@org.springframework.test.context.ActiveProfiles("test")
class CreditRequestApiTests {

    @Autowired MockMvc mvc;
    @Autowired CreditRequestRepository repository;
    @Autowired ObjectMapper json;

    static RequestPostProcessor client1() { return user("sub-client1", "client1", "ROLE_CLIENT"); }
    static RequestPostProcessor client2() { return user("sub-client2", "client2", "ROLE_CLIENT"); }
    static RequestPostProcessor advisor() { return user("sub-advisor1", "advisor1", "ROLE_ADVISOR"); }

    static RequestPostProcessor user(String subject, String username, String role) {
        return jwt().jwt(j -> j.subject(subject).claim("preferred_username", username))
                .authorities(new SimpleGrantedAuthority(role));
    }

    @BeforeEach
    void cleanDatabase() {
        repository.deleteAll();
    }

    String file(RequestPostProcessor who, String amount, int months) throws Exception {
        MvcResult result = mvc.perform(post("/credit-requests").with(who).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":" + amount + ",\"durationMonths\":" + months + "}"))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("reference").asText();
    }

    String decision(String decision, String reason) throws Exception {
        return json.writeValueAsString(reason == null
                ? Map.of("decision", decision)
                : Map.of("decision", decision, "reason", reason));
    }

    // ---- authentication ----

    @Test
    void noToken_is401() throws Exception {
        mvc.perform(get("/credit-requests/mine")).andExpect(status().isUnauthorized());
        mvc.perform(post("/credit-requests").contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":1000,\"durationMonths\":12}")).andExpect(status().isUnauthorized());
    }

    // ---- filing ----

    @Test
    void customerFilesARequest_getsAReferenceAndStatusPending() throws Exception {
        mvc.perform(post("/credit-requests").with(client1()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":25000.50,\"durationMonths\":24}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reference").value(org.hamcrest.Matchers.matchesPattern("CR-[A-Z2-9]{8}")))
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.channel").value("ANGULAR"))
                .andExpect(jsonPath("$.requesterUsername").value("client1"))
                .andExpect(jsonPath("$.amount").value(25000.50))
                .andExpect(jsonPath("$.durationMonths").value(24))
                .andExpect(jsonPath("$.decidedAt").doesNotExist());
    }

    @Test
    void theOwnerIsTheTokenNotTheBody() throws Exception {
        // an "owner" sent in the body is ignored: the request belongs to the signed-in customer
        mvc.perform(post("/credit-requests").with(client1()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1000,\"durationMonths\":12,\"requesterId\":\"sub-client2\",\"requesterUsername\":\"client2\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.requesterUsername").value("client1"));
    }

    @Test
    void invalidAmountOrDuration_is400() throws Exception {
        for (String body : new String[]{
                "{\"amount\":0,\"durationMonths\":12}",
                "{\"amount\":-5,\"durationMonths\":12}",
                "{\"amount\":1000,\"durationMonths\":0}",
                "{\"amount\":1000,\"durationMonths\":361}",
                "{\"durationMonths\":12}",
                "{\"amount\":1000}"}) {
            mvc.perform(post("/credit-requests").with(client1()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest());
        }
        org.junit.jupiter.api.Assertions.assertEquals(0, repository.count());
    }

    @Test
    void anAdvisorCannotFileARequest() throws Exception {
        mvc.perform(post("/credit-requests").with(advisor()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":1000,\"durationMonths\":12}")).andExpect(status().isForbidden());
    }

    // ---- reading: a customer only sees its own requests ----

    @Test
    void aCustomerListsOnlyItsOwnRequests() throws Exception {
        file(client1(), "1000", 12);
        file(client1(), "2000", 24);
        file(client2(), "3000", 36);

        mvc.perform(get("/credit-requests/mine").with(client1()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].requesterUsername").value("client1"))
                .andExpect(jsonPath("$[1].requesterUsername").value("client1"));
        mvc.perform(get("/credit-requests/mine").with(client2()))
                .andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void aCustomerCannotReadAnotherCustomersRequest_is403() throws Exception {
        String reference = file(client1(), "1000", 12);

        mvc.perform(get("/credit-requests/" + reference).with(client1())).andExpect(status().isOk());
        mvc.perform(get("/credit-requests/" + reference).with(client2())).andExpect(status().isForbidden());
    }

    @Test
    void anAdvisorReadsAnyRequest_aCustomerCannotListAll() throws Exception {
        String reference = file(client1(), "1000", 12);
        file(client2(), "2000", 24);

        mvc.perform(get("/credit-requests/" + reference).with(advisor())).andExpect(status().isOk());
        mvc.perform(get("/credit-requests").with(advisor()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(2));
        mvc.perform(get("/credit-requests").with(client1())).andExpect(status().isForbidden());
    }

    @Test
    void unknownReference_is404() throws Exception {
        mvc.perform(get("/credit-requests/CR-UNKNOWN2").with(advisor())).andExpect(status().isNotFound());
    }

    // ---- deciding ----

    @Test
    void aCustomerCannotDecide_is403_andTheRequestStaysPending() throws Exception {
        String reference = file(client1(), "1000", 12);

        mvc.perform(post("/credit-requests/" + reference + "/decision").with(client1())
                        .contentType(MediaType.APPLICATION_JSON).content(decision("ACCEPTED", "I trust myself")))
                .andExpect(status().isForbidden());
        mvc.perform(get("/credit-requests/" + reference).with(client1()))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void theAdvisorAccepts_withAReason_andTheDecisionIsKept() throws Exception {
        String reference = file(client1(), "1000", 12);

        mvc.perform(post("/credit-requests/" + reference + "/decision").with(advisor())
                        .contentType(MediaType.APPLICATION_JSON).content(decision("ACCEPTED", "Sufficient income")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.decisionReason").value("Sufficient income"))
                .andExpect(jsonPath("$.decidedBy").value("advisor1"))
                .andExpect(jsonPath("$.decidedAt").exists());
        // the customer sees the decision
        mvc.perform(get("/credit-requests/" + reference).with(client1()))
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.decisionReason").value("Sufficient income"));
    }

    @Test
    void theAdvisorRefuses_withAReason() throws Exception {
        String reference = file(client2(), "900000", 360);

        mvc.perform(post("/credit-requests/" + reference + "/decision").with(advisor())
                        .contentType(MediaType.APPLICATION_JSON).content(decision("REFUSED", "Debt ratio too high")))
                .andExpect(status().isOk()).andExpect(jsonPath("$.status").value("REFUSED"));
    }

    @Test
    void aDecisionWithoutAReason_is400() throws Exception {
        String reference = file(client1(), "1000", 12);

        for (String body : new String[]{decision("ACCEPTED", null), decision("ACCEPTED", ""), decision("REFUSED", "   ")}) {
            mvc.perform(post("/credit-requests/" + reference + "/decision").with(advisor())
                    .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isBadRequest());
        }
        mvc.perform(get("/credit-requests/" + reference).with(advisor()))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void aDecisionMustBeAcceptedOrRefused() throws Exception {
        String reference = file(client1(), "1000", 12);
        for (String decision : new String[]{"PENDING", "MAYBE"}) {
            mvc.perform(post("/credit-requests/" + reference + "/decision").with(advisor())
                    .contentType(MediaType.APPLICATION_JSON).content(decision(decision, "reason")))
                    .andExpect(status().isBadRequest());
        }
    }

    @Test
    void aDecidedRequestKeepsItsDecision_is409() throws Exception {
        String reference = file(client1(), "1000", 12);
        mvc.perform(post("/credit-requests/" + reference + "/decision").with(advisor())
                .contentType(MediaType.APPLICATION_JSON).content(decision("ACCEPTED", "ok"))).andExpect(status().isOk());

        mvc.perform(post("/credit-requests/" + reference + "/decision").with(advisor())
                        .contentType(MediaType.APPLICATION_JSON).content(decision("REFUSED", "changed my mind")))
                .andExpect(status().isConflict());
        mvc.perform(get("/credit-requests/" + reference).with(advisor()))
                .andExpect(jsonPath("$.status").value("ACCEPTED"))
                .andExpect(jsonPath("$.decisionReason").value("ok"));
    }

    @Test
    void decidingAnUnknownRequest_is404() throws Exception {
        mvc.perform(post("/credit-requests/CR-UNKNOWN2/decision").with(advisor())
                .contentType(MediaType.APPLICATION_JSON).content(decision("ACCEPTED", "ok"))).andExpect(status().isNotFound());
    }

    // ---- the references ----

    @Test
    void referencesAreUnique() throws Exception {
        java.util.Set<String> references = new java.util.HashSet<>();
        for (int i = 0; i < 30; i++) {
            references.add(file(client1(), "1000", 12));
        }
        org.junit.jupiter.api.Assertions.assertEquals(30, references.size());
    }
}
