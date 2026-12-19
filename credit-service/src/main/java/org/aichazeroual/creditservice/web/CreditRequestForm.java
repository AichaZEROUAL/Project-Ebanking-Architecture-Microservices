package org.aichazeroual.creditservice.web;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import org.aichazeroual.creditservice.service.CreditRules;

import java.math.BigDecimal;

/** Body of a filing: the owner is never part of it, it comes from the access token. */
public record CreditRequestForm(
        @NotNull @DecimalMin(value = CreditRules.MIN_AMOUNT, message = "the amount must be at least 1")
        @DecimalMax(value = CreditRules.MAX_AMOUNT, message = "the amount must not exceed 10 000 000")
        BigDecimal amount,
        @NotNull @Min(value = CreditRules.MIN_MONTHS, message = "the duration must be at least 1 month")
        @Max(value = CreditRules.MAX_MONTHS, message = "the duration must not exceed 360 months")
        Integer durationMonths) {
}
