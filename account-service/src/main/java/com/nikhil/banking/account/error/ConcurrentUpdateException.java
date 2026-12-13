package com.nikhil.banking.account.error;

/** A balance update still lost the optimistic-locking race after all retries. */
public class ConcurrentUpdateException extends RuntimeException {

    public ConcurrentUpdateException(String accountNumber, int attempts) {
        super("Account " + accountNumber + " was busy; gave up after " + attempts + " attempts");
    }
}
