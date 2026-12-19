package com.nikhil.banking.notification.notification;

import com.nikhil.banking.notification.event.TransactionEvent;

import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * Decides who is told what about an event. Account numbers are masked to the last 4 digits.
 */
final class NotificationFactory {

    private NotificationFactory() {
    }

    static List<Notification> from(TransactionEvent event) {
        return switch (event.status()) {
            case COMPLETED -> completed(event);
            case FAILED -> List.of(toInitiator(event, NotificationType.TRANSACTION_FAILED,
                    label(event) + " failed",
                    "Your " + label(event).toLowerCase() + " of " + money(event) + " failed"
                            + (event.failureReason() == null ? "." : ": " + event.failureReason())));
            // The reason is left out on purpose: it describes someone else's account.
            case COMPENSATED -> List.of(toInitiator(event, NotificationType.TRANSFER_REVERSED,
                    "Transfer reversed",
                    "Your transfer of " + money(event) + " to " + mask(event.toAccountNumber())
                            + " could not be delivered. The money is back in " + mask(event.fromAccountNumber()) + "."));
            case REVERSAL_FAILED -> List.of(toInitiator(event, NotificationType.TRANSFER_UNDER_REVIEW,
                    "Transfer under review",
                    "Your transfer of " + money(event) + " to " + mask(event.toAccountNumber())
                            + " could not be delivered, and the refund needs a manual check."));
        };
    }

    private static List<Notification> completed(TransactionEvent event) {
        return switch (event.type()) {
            case DEPOSIT -> List.of(toInitiator(event, NotificationType.MONEY_IN, "Deposit completed",
                    money(event) + " was deposited into " + mask(event.toAccountNumber()) + "."));
            case WITHDRAWAL -> List.of(toInitiator(event, NotificationType.MONEY_OUT, "Withdrawal completed",
                    money(event) + " was withdrawn from " + mask(event.fromAccountNumber()) + "."));
            case TRANSFER -> transferred(event);
        };
    }

    private static List<Notification> transferred(TransactionEvent event) {
        List<Notification> result = new ArrayList<>();
        result.add(toInitiator(event, NotificationType.MONEY_OUT, "Transfer sent",
                money(event) + " was sent from " + mask(event.fromAccountNumber())
                        + " to " + mask(event.toAccountNumber()) + "."));
        // Moving money between your own accounts needs only one message.
        if (event.toOwnerId() != null && !event.toOwnerId().equals(event.initiatedBy())) {
            result.add(new Notification(event.eventId(), event.toOwnerId(), NotificationType.MONEY_IN, "Money received",
                    money(event) + " was received in " + mask(event.toAccountNumber())
                            + " from " + mask(event.fromAccountNumber()) + ".",
                    event.transactionReference(), event.occurredAt()));
        }
        return result;
    }

    private static Notification toInitiator(TransactionEvent event, NotificationType type, String title, String message) {
        return new Notification(event.eventId(), event.initiatedBy(), type, title, message,
                event.transactionReference(), event.occurredAt());
    }

    private static String label(TransactionEvent event) {
        return switch (event.type()) {
            case DEPOSIT -> "Deposit";
            case WITHDRAWAL -> "Withdrawal";
            case TRANSFER -> "Transfer";
        };
    }

    private static String money(TransactionEvent event) {
        return event.currency() + " " + event.amount().setScale(2, RoundingMode.UNNECESSARY).toPlainString();
    }

    private static String mask(String accountNumber) {
        return "account ending " + accountNumber.substring(Math.max(0, accountNumber.length() - 4));
    }
}
