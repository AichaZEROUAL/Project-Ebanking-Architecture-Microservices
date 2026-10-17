package org.aichazeroual.aiagent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.UUID;

/**
 * The banking assistant: a ChatClient with a system prompt, a conversation memory
 * and the MCP tools of the micro-services.
 */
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
    private static final String PLAIN_TEXT = "Write plain text: no markdown, no bold, no tables.";
    private static final String MARKDOWN = "Format the answer in markdown when it helps (lists, bold, tables).";

    /** How the answer is displayed: chat apps such as Telegram show markdown symbols as they are. */
    public enum Format { PLAIN_TEXT, MARKDOWN }

    private final ChatClient chatClient;

    // ObjectProvider: the agent still starts (without tools) when the MCP client is disabled
    public AiAgent(ChatClient.Builder chatClientBuilder, ObjectProvider<ToolCallbackProvider> mcpTools) {
        ChatMemory chatMemory = MessageWindowChatMemory.builder().maxMessages(20).build();
        chatClientBuilder
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(MessageChatMemoryAdvisor.builder(chatMemory).build());
        mcpTools.orderedStream().forEach(provider -> chatClientBuilder.defaultToolCallbacks(provider));
        this.chatClient = chatClientBuilder.build();
    }

    /** One-shot question: no memory is kept between two calls. */
    public String askAgent(String question) {
        return askAgent(question, UUID.randomUUID().toString(), Format.MARKDOWN);
    }

    /** Question inside a conversation: the agent remembers the previous messages of the same id. */
    public String askAgent(String question, String conversationId, Format format) {
        return prompt(question, conversationId, format).call().content();
    }

    /** Same as askAgent, but the answer is emitted piece by piece while the model writes it. */
    public Flux<String> streamAgent(String question, String conversationId, Format format) {
        return prompt(question, conversationId, format).stream().content();
    }

    private ChatClient.ChatClientRequestSpec prompt(String question, String conversationId, Format format) {
        String system = SYSTEM_PROMPT + (format == Format.MARKDOWN ? MARKDOWN : PLAIN_TEXT);
        return chatClient.prompt()
                .system(system)
                .user(question)
                .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, conversationId));
    }
}
