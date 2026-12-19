package org.aichazeroual.creditservice.web;

import jakarta.validation.Valid;
import org.aichazeroual.creditservice.domain.Channel;
import org.aichazeroual.creditservice.domain.CreditStatus;
import org.aichazeroual.creditservice.service.CreditRequestService;
import org.aichazeroual.creditservice.service.CreditStats;
import org.aichazeroual.creditservice.service.Requester;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * The access rules (who may call what) are declared in {@code SecurityConfig}; the rule "a customer only
 * reads its own requests" is applied by the service.
 */
@RestController
@RequestMapping("/credit-requests")
public class CreditRequestController {
    private final CreditRequestService service;

    public CreditRequestController(CreditRequestService service) {
        this.service = service;
    }

    /** A customer files a request from the Angular application. */
    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public CreditRequestResponse submit(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody CreditRequestForm form) {
        return CreditRequestResponse.from(
                service.submit(requester(jwt), form.amount(), form.durationMonths(), Channel.ANGULAR));
    }

    /** The requests of the signed-in customer, whatever the channel they were filed from. */
    @GetMapping("/mine")
    public List<CreditRequestResponse> mine(@AuthenticationPrincipal Jwt jwt) {
        return service.findOwnedBy(requester(jwt)).stream().map(CreditRequestResponse::from).toList();
    }

    /** Advisor: every request, optionally filtered by status. */
    @GetMapping
    public List<CreditRequestResponse> all(@RequestParam(required = false) CreditStatus status) {
        return service.findAll(status).stream().map(CreditRequestResponse::from).toList();
    }

    /**
     * Advisor dashboard: pending / accepted / refused requests and the average delay between filing and decision,
     * for the requests filed between {@code from} and {@code to} (yyyy-MM-dd, both optional and included).
     */
    @GetMapping("/stats")
    public CreditStats stats(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return service.stats(from, to);
    }

    @GetMapping("/{reference}")
    public CreditRequestResponse get(@AuthenticationPrincipal Jwt jwt, Authentication authentication,
                                     @PathVariable String reference) {
        boolean advisor = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ADVISOR"));
        return CreditRequestResponse.from(service.findByReference(reference, requester(jwt), advisor));
    }

    /** Advisor: accepts or refuses a pending request, with a reason. */
    @PostMapping("/{reference}/decision")
    public CreditRequestResponse decide(@AuthenticationPrincipal Jwt jwt, @PathVariable String reference,
                                        @Valid @RequestBody DecisionForm form) {
        if (form.decision() == CreditStatus.PENDING) {
            throw new IllegalArgumentException("the decision must be ACCEPTED or REFUSED");
        }
        return CreditRequestResponse.from(service.decide(reference, form.decision(), form.reason(), requester(jwt)));
    }

    private static Requester requester(Jwt jwt) {
        return new Requester(jwt.getSubject(), jwt.getClaimAsString("preferred_username"));
    }
}
