package org.aichazeroual.ebankservice.mcp;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class McpServerConfig {

    /** Publishes the @Tool methods of BankAccountTools as MCP tools. */
    @Bean
    ToolCallbackProvider bankAccountToolCallbacks(BankAccountTools bankAccountTools) {
        return MethodToolCallbackProvider.builder().toolObjects(bankAccountTools).build();
    }
}
