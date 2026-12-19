package org.aichazeroual.creditservice;

import org.aichazeroual.creditservice.telegram.TelegramLinkCodeRepository;
import org.aichazeroual.creditservice.telegram.TelegramLinkRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What a customer does in Angular to link its Telegram account, and who may do it. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:telegram-api-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class TelegramLinkApiTests {

    @Autowired MockMvc mvc;
    @Autowired TelegramLinkCodeRepository codes;
    @Autowired TelegramLinkRepository links;

    static RequestPostProcessor user(String subject, String username, String role) {
        return jwt().jwt(j -> j.subject(subject).claim("preferred_username", username)).authorities(new SimpleGrantedAuthority(role));
    }

    static RequestPostProcessor client1() { return user("sub-client1", "client1", "ROLE_CLIENT"); }
    static RequestPostProcessor advisor() { return user("sub-advisor1", "advisor1", "ROLE_ADVISOR"); }
    static RequestPostProcessor bot() { return user("sub-bot", "service-account-ebank-bot", "ROLE_BOT"); }

    @BeforeEach
    void clean() {
        links.deleteAll();
        codes.deleteAll();
    }

    @Test
    void aCustomerGetsASixDigitCode_validTenMinutes() throws Exception {
        mvc.perform(post("/telegram-link/code").with(client1()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.code").value(org.hamcrest.Matchers.matchesPattern("\\d{6}")))
                .andExpect(jsonPath("$.expiresAt").exists());
        org.junit.jupiter.api.Assertions.assertEquals(1, codes.count());
        org.junit.jupiter.api.Assertions.assertEquals("sub-client1", codes.findAll().get(0).getRequesterId());
    }

    @Test
    void theCodeBelongsToTheSignedInCustomer_notToAnIdentitySentInTheRequest() throws Exception {
        mvc.perform(post("/telegram-link/code?requesterId=sub-client2").with(client1()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"requesterId\":\"sub-client2\"}")).andExpect(status().isCreated());

        org.junit.jupiter.api.Assertions.assertEquals("sub-client1", codes.findAll().get(0).getRequesterId());
    }

    @Test
    void theStatusSaysWhetherTheAccountIsLinked() throws Exception {
        mvc.perform(get("/telegram-link").with(client1()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.linked").value(false));

        links.save(new org.aichazeroual.creditservice.telegram.TelegramLink(42L, "sub-client1", "client1", java.time.Instant.now()));

        mvc.perform(get("/telegram-link").with(client1()))
                .andExpect(jsonPath("$.linked").value(true)).andExpect(jsonPath("$.linkedAt").exists());
    }

    @Test
    void aCustomerUnlinks() throws Exception {
        links.save(new org.aichazeroual.creditservice.telegram.TelegramLink(42L, "sub-client1", "client1", java.time.Instant.now()));

        mvc.perform(delete("/telegram-link").with(client1())).andExpect(status().isNoContent());

        mvc.perform(get("/telegram-link").with(client1())).andExpect(jsonPath("$.linked").value(false));
    }

    @Test
    void aCustomerOnlySeesItsOwnLink() throws Exception {
        links.save(new org.aichazeroual.creditservice.telegram.TelegramLink(42L, "sub-client2", "client2", java.time.Instant.now()));

        mvc.perform(get("/telegram-link").with(client1())).andExpect(jsonPath("$.linked").value(false));
    }

    @Test
    void withoutTokenIs401_andOnlyCustomersLink() throws Exception {
        mvc.perform(post("/telegram-link/code")).andExpect(status().isUnauthorized());
        mvc.perform(get("/telegram-link")).andExpect(status().isUnauthorized());
        mvc.perform(delete("/telegram-link")).andExpect(status().isUnauthorized());
        for (RequestPostProcessor other : new RequestPostProcessor[]{advisor(), bot()}) {
            mvc.perform(post("/telegram-link/code").with(other)).andExpect(status().isForbidden());
            mvc.perform(get("/telegram-link").with(other)).andExpect(status().isForbidden());
            mvc.perform(delete("/telegram-link").with(other)).andExpect(status().isForbidden());
        }
    }
}
