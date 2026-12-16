package com.nikhil.banking.transaction.client;

import java.math.BigDecimal;

public record BalanceChange(BigDecimal amount, String reference) {
}
