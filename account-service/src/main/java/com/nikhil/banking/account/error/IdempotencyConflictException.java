package com.nikhil.banking.account.error;

/** The reference was already used for a different account, type or amount. */
public class IdempotencyConflictException extends RuntimeException {

    public IdempotencyConflictException(String reference) {
        super("Reference " + reference + " was already used for a different balance change");
    }
}
