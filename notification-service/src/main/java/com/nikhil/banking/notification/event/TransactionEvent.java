package com.nikhil.banking.notification.event;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * What transaction-service publishes when a transaction finishes. This is our own copy of the
 * contract (no shared library), so the two services can be deployed separately.
 * Fields we don't know are ignored.
 */
public record TransactionEvent(
        String eventId,
        String transactionReference,
        Type type,
        Status status,
        String fromAccountNumber,
        String toAccountNumber,
        BigDecimal amount,
        String currency,
        Long initiatedBy,
        Long toOwnerId,
        String failureReason,
        Instant occurredAt
) {
    public enum Type { DEPOSIT, WITHDRAWAL, TRANSFER }

    public enum Status { COMPLETED, FAILED, COMPENSATED, REVERSAL_FAILED }

    /** @throws InvalidEventException if a required field is missing */
    public void validate() {
        boolean accountsPresent = type != null && switch (type) {
            case DEPOSIT -> toAccountNumber != null;
            case WITHDRAWAL -> fromAccountNumber != null;
            case TRANSFER -> fromAccountNumber != null && toAccountNumber != null;
        };
        if (!accountsPresent || eventId == null || transactionReference == null || status == null
                || amount == null || currency == null || initiatedBy == null || occurredAt == null) {
            throw new InvalidEventException("Transaction event " + eventId + " is missing required fields");
        }
    }
}
