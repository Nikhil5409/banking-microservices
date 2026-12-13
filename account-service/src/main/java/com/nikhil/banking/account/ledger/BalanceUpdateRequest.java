package com.nikhil.banking.account.ledger;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

/**
 * @param reference unique id chosen by the caller for this exact balance change
 *                  (e.g. "TRF-42-DEBIT"). Sending the same reference again is safe:
 *                  the change is applied once and the original result is returned.
 */
public record BalanceUpdateRequest(
        @NotNull
        @DecimalMin(value = "0.01")
        @Digits(integer = 17, fraction = 2)
        BigDecimal amount,

        @NotBlank
        @Size(max = 64)
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "may only contain letters, digits, '_' and '-'")
        String reference
) {
}
