package com.nikhil.banking.transaction.transaction;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TransactionTest {

    private Transaction transfer() {
        return new Transaction(TransactionType.TRANSFER, "100000000001", "100000000002", 2L,
                new BigDecimal("50.00"), "INR", 1L, "key-1", "hash");
    }

    private Transaction deposit() {
        return new Transaction(TransactionType.DEPOSIT, null, "100000000001", 1L,
                new BigDecimal("50.00"), "INR", 1L, "key-2", "hash");
    }

    @Test
    void transferHappyPath() {
        Transaction tx = transfer();
        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.PENDING);

        tx.markDebited();
        tx.markCompleted();

        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.COMPLETED);
        assertThat(tx.getStatus().isTerminal()).isTrue();
    }

    @Test
    void transferCompensationPath() {
        Transaction tx = transfer();
        tx.markDebited();
        tx.startCompensation("Account is FROZEN");
        tx.markCompensated();

        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.COMPENSATED);
        assertThat(tx.getFailureReason()).isEqualTo("Account is FROZEN");
    }

    @Test
    void transferCannotCompleteBeforeDebit() {
        assertThatThrownBy(() -> transfer().markCompleted()).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cannotCompensateBeforeDebit() {
        assertThatThrownBy(() -> transfer().startCompensation("x")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void depositCompletesDirectlyAndHasNoDebitedStep() {
        Transaction tx = deposit();
        assertThatThrownBy(tx::markDebited).isInstanceOf(IllegalStateException.class);

        tx.markCompleted();
        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.COMPLETED);
    }

    @Test
    void terminalStatesCannotChange() {
        Transaction tx = deposit();
        tx.markFailed("Insufficient funds");

        assertThatThrownBy(tx::markCompleted).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> tx.markFailed("again")).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void longFailureReasonIsTruncated() {
        Transaction tx = deposit();
        tx.markFailed("x".repeat(500));

        assertThat(tx.getFailureReason()).hasSize(255);
    }
}
