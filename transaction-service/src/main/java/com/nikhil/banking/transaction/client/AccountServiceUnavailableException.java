package com.nikhil.banking.transaction.client;

/**
 * account-service didn't give an answer: timeout, connection refused, 5xx,
 * or the circuit breaker is open. We don't know whether the step happened,
 * so it is retried later with the same ledger reference (safe, because
 * account-service applies each reference at most once).
 */
public class AccountServiceUnavailableException extends RuntimeException {

    public AccountServiceUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
