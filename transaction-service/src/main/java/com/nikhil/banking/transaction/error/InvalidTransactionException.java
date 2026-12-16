package com.nikhil.banking.transaction.error;

/** The request is well-formed but can't be carried out (same account, currency mismatch, over the limit). */
public class InvalidTransactionException extends RuntimeException {

    public InvalidTransactionException(String message) {
        super(message);
    }
}
