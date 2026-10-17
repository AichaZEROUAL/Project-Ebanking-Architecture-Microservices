package org.aichazeroual.aiagent.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.aichazeroual.aiagent.AiAgent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Discord chatbot: answers the direct messages sent to the bot and the messages of a server channel
 * that mention it. Discord delivers the text of those messages without the privileged
 * "Message Content" intent. Active only when discord.bot.token is set.
 */
@Component
@ConditionalOnExpression("!'${discord.bot.token:}'.isBlank()")
public class DiscordBot extends ListenerAdapter {
    private static final Logger log = LoggerFactory.getLogger(DiscordBot.class);
    private static final int MAX_MESSAGE_LENGTH = 1900; // Discord limit is 2000 characters

    private final AiAgent aiAgent;
    private final String token;
    private JDA jda;

    public DiscordBot(AiAgent aiAgent, @Value("${discord.bot.token}") String token) {
        this.aiAgent = aiAgent;
        this.token = token.trim();
    }

    @EventListener(ApplicationReadyEvent.class)
    void start() {
        // login in the background so that a slow or failing Discord connection does not block the app
        Thread.ofVirtual().name("discord-login").start(() -> {
            try {
                jda = JDABuilder.createLight(token, GatewayIntent.GUILD_MESSAGES, GatewayIntent.DIRECT_MESSAGES)
                        .addEventListeners(this)
                        .build()
                        .awaitReady();
                log.info("Discord bot started: {}", jda.getSelfUser().getName());
            } catch (Exception e) {
                log.error("Discord bot disabled, the token was rejected or Discord is unreachable: {}", sanitize(e));
            }
        });
    }

    @jakarta.annotation.PreDestroy
    void stop() {
        if (jda != null) {
            jda.shutdown();
        }
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        if (event.getAuthor().isBot()) {
            return; // never answer a bot (including ourselves)
        }
        Message message = event.getMessage();
        boolean direct = !event.isFromGuild();
        boolean mentioned = message.getMentions().isMentioned(event.getJDA().getSelfUser());
        if (!direct && !mentioned) {
            return;
        }
        String selfId = event.getJDA().getSelfUser().getId();
        String question = message.getContentRaw().replaceAll("<@!?" + selfId + ">", "").trim();
        if (question.isEmpty()) {
            return;
        }
        log.info("Discord message received ({}, {} characters)", direct ? "direct" : "mention", question.length());
        // one virtual thread per message: a slow answer does not block the other conversations
        Thread.ofVirtual().start(() -> answer(event, question));
    }

    private void answer(MessageReceivedEvent event, String question) {
        try {
            event.getChannel().sendTyping().queue();
            // one memory per channel and user
            String conversationId = "discord-" + event.getChannel().getId() + "-" + event.getAuthor().getId();
            String reply = aiAgent.askAgent(question, conversationId, AiAgent.Format.PLAIN_TEXT);
            if (reply == null || reply.isBlank()) {
                reply = "Je n'ai pas de réponse.";
            }
            for (int start = 0; start < reply.length(); start += MAX_MESSAGE_LENGTH) {
                event.getChannel()
                        .sendMessage(reply.substring(start, Math.min(reply.length(), start + MAX_MESSAGE_LENGTH)))
                        .queue();
            }
            log.info("Discord reply sent");
        } catch (Exception e) {
            log.error("Discord message failed: {}", sanitize(e));
            event.getChannel().sendMessage("Désolé, une erreur est survenue. Réessayez dans un instant.").queue();
        }
    }

    private String sanitize(Exception e) {
        return String.valueOf(e).replace(token, "***");
    }
}
