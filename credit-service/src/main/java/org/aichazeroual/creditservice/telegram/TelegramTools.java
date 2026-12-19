package org.aichazeroual.creditservice.telegram;

import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditRequest;
import org.aichazeroual.creditservice.service.CreditRequestService;
import org.aichazeroual.creditservice.service.CreditRules;
import org.aichazeroual.creditservice.service.Requester;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.tool.method.MethodToolCallbackProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * Tools of the MCP server of credit-service, called by the Telegram bot. The whole MCP endpoint is reserved to the
 * role BOT (the service account of the bot): see SecurityConfig.
 */
@Component
public class TelegramTools {
    private static final Logger log = LoggerFactory.getLogger(TelegramTools.class);

    private final TelegramLinkService links;
    private final CreditRequestService credit;

    public TelegramTools(TelegramLinkService links, CreditRequestService credit) {
        this.links = links;
        this.credit = credit;
    }

    @Tool(description = "Link a Telegram account to the E-Bank customer who generated the given 6-digit code in the web application")
    public LinkResult linkTelegramAccount(
            @ToolParam(description = "The Telegram user id of the person writing to the bot") Long telegramUserId,
            @ToolParam(description = "The 6-digit code shown to the customer in the web application") String code) {
        return links.link(telegramUserId, code);
    }

    @Tool(description = "Tell whether a Telegram account is linked to an E-Bank customer")
    public LinkStatusResult telegramLinkStatus(
            @ToolParam(description = "The Telegram user id of the person writing to the bot") Long telegramUserId) {
        return links.findByTelegramUser(telegramUserId)
                .map(link -> new LinkStatusResult(true, link.getRequesterUsername()))
                .orElse(new LinkStatusResult(false, null));
    }

    /**
     * Files a credit request for the customer linked to this Telegram account, through the same rules as the web
     * application. The customer is never taken from the arguments: only from the link made in Angular. The bot calls
     * this tool only after the customer has explicitly confirmed a summary, and gives the same confirmationId if it
     * repeats the call, which therefore never files two requests.
     */
    @Tool(description = "File a credit request for the customer linked to a Telegram account, after the customer explicitly confirmed it")
    public SubmitResult submitCreditRequest(
            @ToolParam(description = "The Telegram user id of the person writing to the bot") Long telegramUserId,
            @ToolParam(description = "Amount requested in MAD") BigDecimal amount,
            @ToolParam(description = "Duration in months") Integer durationMonths,
            @ToolParam(description = "Unique id of this confirmation: a repeated call with the same id files only one request") String confirmationId) {
        if (confirmationId == null || confirmationId.isBlank() || confirmationId.length() > 100) {
            return new SubmitResult(false, null, null, "Confirmation invalide : la demande n'a pas été enregistrée.");
        }
        var link = links.findByTelegramUser(telegramUserId);
        if (link.isEmpty()) {
            return new SubmitResult(false, null, null,
                    "Ce compte Telegram n'est pas associé à un compte E-Bank. Associez-le d'abord avec /lier.");
        }
        String problem = CreditRules.problemWith(amount, durationMonths);
        if (problem != null) {
            return new SubmitResult(false, null, null, problem + " La demande n'a pas été enregistrée.");
        }
        Requester customer = new Requester(link.get().getRequesterId(), link.get().getRequesterUsername());
        String key = "telegram:" + confirmationId;
        CreditRequest request;
        try {
            request = credit.submitOnce(customer, amount, durationMonths, Channel.TELEGRAM, key);
        } catch (DataIntegrityViolationException sameMoment) {
            // the same confirmation was filed at the same moment by another call: that request is the one
            request = credit.findByIdempotencyKey(key).orElseThrow(() -> sameMoment);
        }
        log.info("Credit request {} filed from Telegram for {}", request.getReference(), customer.username());
        return new SubmitResult(true, request.getReference(), request.getStatus().name(),
                "Votre demande est enregistrée.");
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
