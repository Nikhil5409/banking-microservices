package com.nikhil.banking.account.account;

import jakarta.validation.constraints.NotNull;

/** No owner and no starting balance here: the owner comes from the token and every account starts at 0. */
public record CreateAccountRequest(@NotNull AccountType type) {
}
