package org.aichazeroual.aiagent;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

// A dummy key lets the context start without secrets.properties; the MCP client is disabled so that
// the test does not need the micro-services. No call is made to Gemini.
@SpringBootTest
@TestPropertySource(properties = {
        "spring.ai.google.genai.api-key=test-key",
        "spring.ai.mcp.client.enabled=false"
})
class AiAgentApplicationTests {

    @Test
    void contextLoads() {
    }

}
