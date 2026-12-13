package com.nikhil.banking.account.error;

public class InsufficientFundsException extends RuntimeException {

    public InsufficientFundsException(String accountNumber) {
        super("Insufficient funds in account " + accountNumber);
    }
}
