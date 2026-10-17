package org.aichazeroual.aiagent.web;

import org.aichazeroual.aiagent.AiAgent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ChatRestController {
    private final AiAgent aiAgent;

    public ChatRestController(AiAgent aiAgent) {
        this.aiAgent = aiAgent;
    }

    /**
     * Without conversationId the question is answered alone; with a conversationId the agent
     * remembers the previous questions of the same conversation. The answer is markdown.
     */
    @GetMapping("/chat")
    public String chat(@RequestParam String question,
                       @RequestParam(required = false) String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return aiAgent.askAgent(question);
        }
        return aiAgent.askAgent(question, "web-" + conversationId, AiAgent.Format.MARKDOWN);
    }
}
