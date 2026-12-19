package org.aichazeroual.aiagent.telegram;

import org.aichazeroual.aiagent.AiAgent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Telegram chatbot: reads the messages sent to the bot (long polling on the Bot API, no public URL
 * needed), asks the AI agent and sends the answer back. Active only when telegram.bot.token is set.
 */
@Component
@ConditionalOnExpression("!'${telegram.bot.token:}'.isBlank()")
public class TelegramBot {
    private static final Logger log = LoggerFactory.getLogger(TelegramBot.class);
    private static final int MAX_MESSAGE_LENGTH = 4000; // Telegram limit is 4096 characters
    private static final ParameterizedTypeReference<Map<String, Object>> JSON_MAP = new ParameterizedTypeReference<>() {};

    private final AiAgent aiAgent;
    private final TelegramCommands commands;
    private final String token;
    private final RestClient http;
    private volatile boolean running = true;

    public TelegramBot(AiAgent aiAgent, TelegramCommands commands, @Value("${telegram.bot.token}") String token) {
        this.aiAgent = aiAgent;
        this.commands = commands;
        this.token = token.trim();
        this.http = RestClient.builder().baseUrl("https://api.telegram.org/bot" + this.token).build();
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        Thread.ofVirtual().name("telegram-polling").start(this::pollMessages);
    }

    @jakarta.annotation.PreDestroy
    void stop() {
        running = false;
    }

    private void pollMessages() {
        try {
            Map<String, Object> me = http.get().uri("/getMe").retrieve().body(JSON_MAP);
            Map<?, ?> bot = (Map<?, ?>) me.get("result");
            log.info("Telegram bot started: @{}", bot.get("username"));
        } catch (Exception e) {
            log.error("Telegram bot disabled, the token was rejected or Telegram is unreachable: {}", sanitize(e));
            return;
        }
        long offset = 0;
        while (running) {
            try {
                long currentOffset = offset;
                Map<String, Object> response = http.get()
                        .uri(uri -> uri.path("/getUpdates")
                                .queryParam("timeout", 30)
                                .queryParam("offset", currentOffset)
                                .build())
                        .retrieve().body(JSON_MAP);
                for (Object item : (List<?>) response.get("result")) {
                    Map<?, ?> update = (Map<?, ?>) item;
                    offset = ((Number) update.get("update_id")).longValue() + 1;
                    handleUpdate(update);
                }
            } catch (Exception e) {
                log.warn("Telegram polling error, retrying in 5 s: {}", sanitize(e));
                sleep(5000);
            }
        }
    }

    private void handleUpdate(Map<?, ?> update) {
        Map<?, ?> message = (Map<?, ?>) update.get("message");
        if (message == null || !(message.get("text") instanceof String text)) {
            return; // not a text message
        }
        long chatId = ((Number) ((Map<?, ?>) message.get("chat")).get("id")).longValue();
        // the identity of the sender, given by Telegram itself (never taken from the text of the message)
        long userId = message.get("from") instanceof Map<?, ?> from && from.get("id") instanceof Number id
                ? id.longValue() : chatId;
        log.info("Telegram message received (chat {}, {} characters)", chatId, text.length());
        // one virtual thread per message: a slow answer does not block the other conversations
        Thread.ofVirtual().start(() -> answer(chatId, userId, text));
    }

    private void answer(long chatId, long userId, String text) {
        try {
            Optional<String> commandAnswer = commands.handle(userId, text);   // /start, /lier, /aide...
            if (commandAnswer.isPresent()) {
                send(chatId, commandAnswer.get());
                return;
            }
            sendAction(chatId, "typing");
            String reply = aiAgent.askAgent(text, "telegram-" + chatId, AiAgent.Format.PLAIN_TEXT);
            send(chatId, reply == null || reply.isBlank() ? "Je n'ai pas de réponse." : reply);
            log.info("Telegram reply sent (chat {})", chatId);
        } catch (Exception e) {
            log.error("Telegram message failed (chat {}): {}", chatId, sanitize(e));
            try {
                send(chatId, "Désolé, une erreur est survenue. Réessayez dans un instant.");
            } catch (Exception ignored) {
                // nothing more to do
            }
        }
    }

    private void send(long chatId, String text) {
        for (int start = 0; start < text.length(); start += MAX_MESSAGE_LENGTH) {
            String chunk = text.substring(start, Math.min(text.length(), start + MAX_MESSAGE_LENGTH));
            http.post().uri("/sendMessage").contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("chat_id", chatId, "text", chunk))
                    .retrieve().toBodilessEntity();
        }
    }

    private void sendAction(long chatId, String action) {
        http.post().uri("/sendChatAction").contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("chat_id", chatId, "action", action))
                .retrieve().toBodilessEntity();
    }

    /** Errors of the HTTP client contain the request URL, which contains the token: never log it. */
    private String sanitize(Exception e) {
        return String.valueOf(e).replace(token, "***");
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
