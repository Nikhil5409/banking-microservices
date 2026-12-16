package com.nikhil.banking.transaction.transaction;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

import java.math.BigDecimal;

/** Request bodies for the three money operations. */
public final class MoneyRequests {

    private static final String ACCOUNT_NUMBER = "^\\d{12}$";
    private static final String ACCOUNT_NUMBER_MESSAGE = "must be a 12-digit account number";

    private MoneyRequests() {
    }

    public record DepositRequest(
            @NotBlank @Pattern(regexp = ACCOUNT_NUMBER, message = ACCOUNT_NUMBER_MESSAGE) String accountNumber,
            @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount
    ) {
    }

    public record WithdrawalRequest(
            @NotBlank @Pattern(regexp = ACCOUNT_NUMBER, message = ACCOUNT_NUMBER_MESSAGE) String accountNumber,
            @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount
    ) {
    }

    public record TransferRequest(
            @NotBlank @Pattern(regexp = ACCOUNT_NUMBER, message = ACCOUNT_NUMBER_MESSAGE) String fromAccountNumber,
            @NotBlank @Pattern(regexp = ACCOUNT_NUMBER, message = ACCOUNT_NUMBER_MESSAGE) String toAccountNumber,
            @NotNull @DecimalMin("0.01") @Digits(integer = 17, fraction = 2) BigDecimal amount
    ) {
    }
}
