package org.aichazeroual.aiagent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/** The banking assistant: a ChatClient with a system prompt and the MCP tools of the micro-services. */
@Component
public class AiAgent {
    private static final String SYSTEM_PROMPT = """
            You are the virtual assistant of an e-banking application.
            You help the users with their bank customers and bank accounts.
            Always use the available tools to read or change the data: never invent customers,
            accounts or balances. To find the accounts of a customer given by name, first look the
            customer up to get its id.
            Answer in the language of the user, briefly and politely.
            If a tool fails or the information does not exist, say so.
            """;

    private final ChatClient chatClient;

    // ObjectProvider: the agent still starts (without tools) when the MCP client is disabled
    public AiAgent(ChatClient.Builder chatClientBuilder, ObjectProvider<ToolCallbackProvider> mcpTools) {
        chatClientBuilder.defaultSystem(SYSTEM_PROMPT);
        mcpTools.orderedStream().forEach(provider -> chatClientBuilder.defaultToolCallbacks(provider));
        this.chatClient = chatClientBuilder.build();
    }

    public String askAgent(String question) {
        return chatClient.prompt()
                .user(question)
                .call()
                .content();
    }
}
