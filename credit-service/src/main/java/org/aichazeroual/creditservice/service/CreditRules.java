package org.aichazeroual.creditservice.service;

import java.math.BigDecimal;

/** The limits of a credit request, the same for every channel (Angular form, Telegram bot). */
public final class CreditRules {
    public static final String MIN_AMOUNT = "1.00";
    public static final String MAX_AMOUNT = "10000000.00";
    public static final int MIN_MONTHS = 1;
    public static final int MAX_MONTHS = 360;

    private CreditRules() {
    }

    /** @return a message for the customer when the values are not acceptable, otherwise null */
    public static String problemWith(BigDecimal amount, Integer durationMonths) {
        if (amount == null || amount.compareTo(new BigDecimal(MIN_AMOUNT)) < 0 || amount.compareTo(new BigDecimal(MAX_AMOUNT)) > 0) {
            return "Le montant doit être compris entre 1 et 10 000 000 MAD.";
        }
        if (durationMonths == null || durationMonths < MIN_MONTHS || durationMonths > MAX_MONTHS) {
            return "La durée doit être comprise entre 1 et 360 mois.";
        }
        return null;
    }
}
