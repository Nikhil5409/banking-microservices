package com.nikhil.banking.account.ledger;

import java.math.BigDecimal;

/**
 * @param replayed true when this reference had already been applied and nothing changed now
 */
public record BalanceUpdateResponse(
        String accountNumber,
        String reference,
        EntryType type,
        BigDecimal amount,
        BigDecimal balanceAfter,
        boolean replayed
) {
}
