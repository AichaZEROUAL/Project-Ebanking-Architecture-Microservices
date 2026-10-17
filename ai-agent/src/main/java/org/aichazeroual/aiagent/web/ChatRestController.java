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

    @GetMapping("/chat")
    public String chat(@RequestParam String question) {
        return aiAgent.askAgent(question);
    }
}
