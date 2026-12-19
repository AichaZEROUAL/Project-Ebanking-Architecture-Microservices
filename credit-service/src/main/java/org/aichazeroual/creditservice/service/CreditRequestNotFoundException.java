package org.aichazeroual.creditservice.service;

public class CreditRequestNotFoundException extends RuntimeException {
    public CreditRequestNotFoundException(String reference) {
        super("Credit request " + reference + " not found");
    }
}
