package org.aichazeroual.customerservice.mcp;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class McpServerConfig {

    /** Publishes the @Tool methods of CustomerTools as MCP tools. */
    @Bean
    ToolCallbackProvider customerToolCallbacks(CustomerTools customerTools) {
        return MethodToolCallbackProvider.builder().toolObjects(customerTools).build();
    }
}
