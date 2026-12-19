package org.aichazeroual.creditservice.service;

public class CreditRequestAlreadyDecidedException extends RuntimeException {
    public CreditRequestAlreadyDecidedException(String reference, String status) {
        super("Credit request " + reference + " is already " + status + ": its decision cannot change");
    }
}
