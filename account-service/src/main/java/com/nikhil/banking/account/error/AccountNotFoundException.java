package com.nikhil.banking.account.error;

/**
 * Also thrown when the account exists but belongs to someone else,
 * so callers can't probe which account numbers exist.
 */
public class AccountNotFoundException extends RuntimeException {

    public AccountNotFoundException(String accountNumber) {
        super("Account not found: " + accountNumber);
    }
}
