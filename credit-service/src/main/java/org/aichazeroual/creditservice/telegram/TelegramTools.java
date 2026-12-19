package org.aichazeroual.creditservice.telegram;

import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.stereotype.Component;

/**
 * Tools of the MCP server of credit-service, called by the Telegram bot. The whole MCP endpoint is reserved to the
 * role BOT (the service account of the bot): see SecurityConfig.
 */
@Component
public class TelegramTools {
    private final TelegramLinkService links;

    public TelegramTools(TelegramLinkService links) {
        this.links = links;
    }

    @Tool(description = "Link a Telegram account to the E-Bank customer who generated the given 6-digit code in the web application")
    public LinkResult linkTelegramAccount(
            @ToolParam(description = "The Telegram user id of the person writing to the bot") Long telegramUserId,
            @ToolParam(description = "The 6-digit code shown to the customer in the web application") String code) {
        return links.link(telegramUserId, code);
    }

    @Configuration
    static class McpServerConfig {
        /** Publishes the @Tool methods of TelegramTools as MCP tools. */
        @Bean
        ToolCallbackProvider telegramToolCallbacks(TelegramTools tools) {
            return MethodToolCallbackProvider.builder().toolObjects(tools).build();
        }
    }
}
