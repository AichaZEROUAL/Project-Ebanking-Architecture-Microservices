package org.aichazeroual.aiagent.web;

import org.aichazeroual.aiagent.AiAgent;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;
import reactor.core.Disposable;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

@RestController
public class ChatRestController {
    private static final MediaType PLAIN_TEXT_UTF8 = new MediaType("text", "plain", StandardCharsets.UTF_8);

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

    /**
     * Same as /chat, but the markdown answer is sent while the model writes it: every piece is
     * written to the response and flushed at once, so the client can display the text progressively.
     */
    @GetMapping("/chat/stream")
    public ResponseEntity<ResponseBodyEmitter> chatStream(@RequestParam String question,
                                                          @RequestParam String conversationId) {
        ResponseBodyEmitter emitter = new ResponseBodyEmitter(0L); // 0 = no timeout: the model may be slow
        Disposable subscription = aiAgent
                .streamAgent(question, "web-" + conversationId, AiAgent.Format.MARKDOWN)
                .subscribe(
                        piece -> {
                            try {
                                emitter.send(piece, PLAIN_TEXT_UTF8); // send() also flushes
                            } catch (IOException | IllegalStateException e) {
                                emitter.completeWithError(e); // the client left
                            }
                        },
                        emitter::completeWithError,
                        emitter::complete);
        // stop asking the model when the client closes the connection or the stream is over
        emitter.onCompletion(subscription::dispose);
        emitter.onError(error -> subscription.dispose());
        return ResponseEntity.ok().contentType(PLAIN_TEXT_UTF8).body(emitter);
    }
}
