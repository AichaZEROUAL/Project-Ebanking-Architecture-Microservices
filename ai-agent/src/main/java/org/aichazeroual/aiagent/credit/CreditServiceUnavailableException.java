package org.aichazeroual.aiagent.credit;

/** credit-service could not be reached or answered with an error: the customer is asked to try again later. */
public class CreditServiceUnavailableException extends RuntimeException {
    public CreditServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
