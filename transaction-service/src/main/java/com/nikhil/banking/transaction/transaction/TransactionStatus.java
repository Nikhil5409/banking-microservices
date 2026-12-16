package com.nikhil.banking.transaction.transaction;

/**
 * Where a transaction is in its life. A transfer normally goes
 * PENDING → DEBITED → COMPLETED. If the receiving account rejects the credit
 * after the sender was debited, the money is sent back:
 * DEBITED → COMPENSATING → COMPENSATED.
 */
public enum TransactionStatus {
    /** Recorded, nothing moved yet. */
    PENDING(false),
    /** Transfer only: money taken from the sender, not yet given to the receiver. */
    DEBITED(false),
    /** Finished successfully. */
    COMPLETED(true),
    /** Rejected before any money moved (e.g. insufficient funds). */
    FAILED(true),
    /** Transfer only: the credit was rejected, so the sender is being refunded. */
    COMPENSATING(false),
    /** Transfer only: the sender was refunded; no money moved in the end. */
    COMPENSATED(true),
    /** Transfer only: the refund itself was rejected; needs a person to look at it. */
    REVERSAL_FAILED(true);

    private final boolean terminal;

    TransactionStatus(boolean terminal) {
        this.terminal = terminal;
    }

    public boolean isTerminal() {
        return terminal;
    }
}
