package com.nikhil.banking.notification.notification;

import java.time.Instant;

public record NotificationResponse(
        String reference,
        NotificationType type,
        String title,
        String message,
        String transactionReference,
        boolean read,
        Instant occurredAt
) {
    static NotificationResponse from(Notification n) {
        return new NotificationResponse(n.getReference(), n.getType(), n.getTitle(), n.getMessage(),
                n.getTransactionReference(), n.getReadAt() != null, n.getOccurredAt());
    }
}
