package com.nikhil.banking.transaction.transaction;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record TransactionResponse(
        String reference,
        TransactionType type,
        TransactionStatus status,
        String fromAccountNumber,
        String toAccountNumber,
        BigDecimal amount,
        String currency,
        String failureReason,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static TransactionResponse from(Transaction tx) {
        return new TransactionResponse(
                tx.getReference(), tx.getType(), tx.getStatus(),
                tx.getFromAccountNumber(), tx.getToAccountNumber(),
                tx.getAmount(), tx.getCurrency(), tx.getFailureReason(),
                tx.getCreatedAt(), tx.getUpdatedAt());
    }
}
