package org.aichazeroual.creditservice.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.aichazeroual.creditservice.domain.CreditStatus;

/** The advisor's decision: ACCEPTED or REFUSED, always with a reason. */
public record DecisionForm(
        @NotNull(message = "the decision is required (ACCEPTED or REFUSED)") CreditStatus decision,
        @NotBlank(message = "the reason is required") @Size(max = 1000, message = "the reason is too long") String reason) {
}
