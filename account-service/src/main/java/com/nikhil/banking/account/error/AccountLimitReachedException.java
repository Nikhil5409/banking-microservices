package com.nikhil.banking.account.error;

public class AccountLimitReachedException extends RuntimeException {

    public AccountLimitReachedException(int limit) {
        super("A user can have at most " + limit + " open accounts");
    }
}
