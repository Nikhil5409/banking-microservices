package com.nikhil.banking.account.ledger;

import com.nikhil.banking.account.account.Account;
import com.nikhil.banking.account.account.AccountStatus;

/** What another service needs to know before moving money: who owns the account and whether it is usable. */
public record InternalAccountResponse(
        String accountNumber,
        Long ownerId,
        AccountStatus status,
        String currency
) {
    public static InternalAccountResponse from(Account account) {
        return new InternalAccountResponse(
                account.getAccountNumber(), account.getOwnerId(), account.getStatus(), account.getCurrency());
    }
}
