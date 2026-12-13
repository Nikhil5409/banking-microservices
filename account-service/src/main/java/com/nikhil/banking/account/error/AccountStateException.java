package com.nikhil.banking.account.error;

/** The account's status doesn't allow this operation (e.g. debiting a frozen account). */
public class AccountStateException extends RuntimeException {

    public AccountStateException(String message) {
        super(message);
    }
}
