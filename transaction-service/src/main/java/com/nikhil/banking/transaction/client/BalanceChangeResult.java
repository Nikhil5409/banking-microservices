package com.nikhil.banking.transaction.client;

import java.math.BigDecimal;

public record BalanceChangeResult(
        String accountNumber,
        String reference,
        String type,
        BigDecimal amount,
        BigDecimal balanceAfter,
        boolean replayed
) {
}
