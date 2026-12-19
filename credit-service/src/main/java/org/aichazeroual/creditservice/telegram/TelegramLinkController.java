package org.aichazeroual.creditservice.telegram;

import org.aichazeroual.creditservice.service.Requester;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Optional;

/**
 * What a signed-in customer does in Angular to link its Telegram account. The identity is the one of the access
 * token: a customer can only create a code for itself.
 */
@RestController
@RequestMapping("/telegram-link")
public class TelegramLinkController {
    private final TelegramLinkService service;

    public TelegramLinkController(TelegramLinkService service) {
        this.service = service;
    }

    /** A new 6-digit code, valid a few minutes, to send to the bot with the command /lier. */
    @PostMapping("/code")
    @ResponseStatus(HttpStatus.CREATED)
    public TelegramLinkResponses.CodeResponse newCode(@AuthenticationPrincipal Jwt jwt) {
        TelegramLinkCode code = service.generateCode(requester(jwt));
        return new TelegramLinkResponses.CodeResponse(code.getCode(), code.getExpiresAt());
    }

    @GetMapping
    public TelegramLinkResponses.StatusResponse status(@AuthenticationPrincipal Jwt jwt) {
        Optional<TelegramLink> link = service.statusOf(requester(jwt));
        return new TelegramLinkResponses.StatusResponse(link.isPresent(), link.map(TelegramLink::getLinkedAt).orElse(null));
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink(@AuthenticationPrincipal Jwt jwt) {
        service.unlink(requester(jwt));
    }

    private static Requester requester(Jwt jwt) {
        return new Requester(jwt.getSubject(), jwt.getClaimAsString("preferred_username"));
    }
}
