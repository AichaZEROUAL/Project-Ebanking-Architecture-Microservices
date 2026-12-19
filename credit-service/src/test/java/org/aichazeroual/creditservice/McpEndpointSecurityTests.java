package org.aichazeroual.creditservice;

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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The MCP endpoint (tools of the Telegram bot) is reserved to the service account of the bot. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:mcp-security-test;DB_CLOSE_DELAY=-1",
        "eureka.client.enabled=false"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
class McpEndpointSecurityTests {

    static final String INITIALIZE = """
            {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},
             "clientInfo":{"name":"test","version":"1"}}}""";

    @Autowired MockMvc mvc;

    static RequestPostProcessor user(String role) {
        return jwt().jwt(j -> j.subject("sub-" + role).claim("preferred_username", role))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role));
    }

    org.springframework.test.web.servlet.ResultActions initialize(RequestPostProcessor who) throws Exception {
        var request = post("/mcp").contentType(MediaType.APPLICATION_JSON)
                .accept(MediaType.APPLICATION_JSON, MediaType.TEXT_EVENT_STREAM).content(INITIALIZE);
        return mvc.perform(who == null ? request : request.with(who));
    }

    @Test
    void withoutAToken_is401() throws Exception {
        initialize(null).andExpect(status().isUnauthorized());
    }

    @Test
    void aCustomer_anAdvisor_cannotUseTheBotTools_is403() throws Exception {
        initialize(user("CLIENT")).andExpect(status().isForbidden());
        initialize(user("ADVISOR")).andExpect(status().isForbidden());
    }

    @Test
    void theServiceAccountOfTheBot_isAccepted() throws Exception {
        initialize(user("BOT")).andExpect(status().isOk());
    }
}
