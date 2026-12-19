package com.nikhil.banking.notification.notification;

import com.nikhil.banking.notification.event.InvalidEventException;
import com.nikhil.banking.notification.event.TransactionEvent;
import com.nikhil.banking.notification.event.TransactionEvent.Status;
import com.nikhil.banking.notification.event.TransactionEvent.Type;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

class NotificationFactoryTest {

    private static final long ALICE = 1;
    private static final long BOB = 2;

    private static TransactionEvent event(Type type, Status status, Long toOwner, String reason) {
        String from = type == Type.DEPOSIT ? null : "100000000001";
        String to = type == Type.WITHDRAWAL ? null : "100000000002";
        return new TransactionEvent("evt", "tx-ref", type, status, from, to,
                new BigDecimal("250.5"), "INR", ALICE, toOwner, reason, Instant.now());
    }

    @Test
    void completedTransferTellsSenderAndReceiver() {
        List<Notification> result = NotificationFactory.from(event(Type.TRANSFER, Status.COMPLETED, BOB, null));

        assertThat(result).extracting(Notification::getUserId, Notification::getType).containsExactly(
                tuple(ALICE, NotificationType.MONEY_OUT),
                tuple(BOB, NotificationType.MONEY_IN));
        assertThat(result.get(0).getMessage())
                .isEqualTo("INR 250.50 was sent from account ending 0001 to account ending 0002.");
        assertThat(result).noneMatch(n -> n.getMessage().contains("100000000001"));
    }

    @Test
    void transferBetweenOwnAccountsGivesOneNotification() {
        assertThat(NotificationFactory.from(event(Type.TRANSFER, Status.COMPLETED, ALICE, null))).hasSize(1);
    }

    @Test
    void depositAndWithdrawal() {
        assertThat(NotificationFactory.from(event(Type.DEPOSIT, Status.COMPLETED, ALICE, null)))
                .singleElement().extracting(Notification::getType).isEqualTo(NotificationType.MONEY_IN);
        assertThat(NotificationFactory.from(event(Type.WITHDRAWAL, Status.COMPLETED, null, null)))
                .singleElement().extracting(Notification::getType).isEqualTo(NotificationType.MONEY_OUT);
    }

    @Test
    void failureIsToldOnlyToTheInitiator() {
        assertThat(NotificationFactory.from(event(Type.TRANSFER, Status.FAILED, BOB, "Insufficient funds")))
                .singleElement().satisfies(n -> {
                    assertThat(n.getUserId()).isEqualTo(ALICE);
                    assertThat(n.getMessage()).isEqualTo("Your transfer of INR 250.50 failed: Insufficient funds");
                });
    }

    @Test
    void reversalDoesNotRevealTheReceiversAccountState() {
        assertThat(NotificationFactory.from(event(Type.TRANSFER, Status.COMPENSATED, BOB, "Account is FROZEN")))
                .singleElement().satisfies(n -> {
                    assertThat(n.getType()).isEqualTo(NotificationType.TRANSFER_REVERSED);
                    assertThat(n.getMessage()).doesNotContain("FROZEN");
                });
        assertThat(NotificationFactory.from(event(Type.TRANSFER, Status.REVERSAL_FAILED, BOB, "x")))
                .singleElement().extracting(Notification::getType).isEqualTo(NotificationType.TRANSFER_UNDER_REVIEW);
    }

    @Test
    void eventWithoutRequiredFieldsIsInvalid() {
        var broken = new TransactionEvent("evt", "tx", Type.TRANSFER, Status.COMPLETED, "100000000001", null,
                BigDecimal.ONE, "INR", ALICE, BOB, null, Instant.now());

        assertThatThrownBy(broken::validate).isInstanceOf(InvalidEventException.class);
    }
}
