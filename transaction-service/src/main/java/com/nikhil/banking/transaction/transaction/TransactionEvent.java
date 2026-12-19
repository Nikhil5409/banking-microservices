package com.nikhil.banking.transaction.transaction;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Published to Kafka when a transaction finishes, successfully or not.
 * Other services depend on this JSON: add fields freely, but don't rename or remove them.
 */
public record TransactionEvent(
        String eventId,
        String transactionReference,
        TransactionType type,
        TransactionStatus status,
        String fromAccountNumber,
        String toAccountNumber,
        BigDecimal amount,
        String currency,
        Long initiatedBy,
        Long toOwnerId,
        String failureReason,
        Instant occurredAt
) {
    static TransactionEvent of(Transaction tx) {
        return new TransactionEvent(UUID.randomUUID().toString(), tx.getReference(), tx.getType(), tx.getStatus(),
                tx.getFromAccountNumber(), tx.getToAccountNumber(), tx.getAmount(), tx.getCurrency(),
                tx.getInitiatedBy(), tx.getToOwnerId(), tx.getFailureReason(), Instant.now());
    }
}
