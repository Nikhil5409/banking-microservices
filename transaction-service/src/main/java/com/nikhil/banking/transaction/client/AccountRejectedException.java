package com.nikhil.banking.transaction.client;

/**
 * account-service answered with a definite "no" (4xx): insufficient funds,
 * frozen account, unknown account... Nothing was changed on its side, and
 * retrying won't help. Not counted as a failure by the circuit breaker.
 */
public class AccountRejectedException extends RuntimeException {

    private final int status;

    public AccountRejectedException(int status, String detail) {
        super(detail);
        this.status = status;
    }

    public int getStatus() {
        return status;
    }

    public boolean isNotFound() {
        return status == 404;
    }
}
