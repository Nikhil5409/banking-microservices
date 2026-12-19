package com.nikhil.banking.transaction.transaction;

import com.nikhil.banking.transaction.client.AccountGateway;
import com.nikhil.banking.transaction.client.AccountRejectedException;
import com.nikhil.banking.transaction.client.AccountServiceUnavailableException;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Component;

/**
 * Moves a transaction forward, one step at a time, until it is finished
 * or account-service stops answering. This is an orchestrated saga:
 *
 * <pre>
 * DEPOSIT     PENDING --credit--> COMPLETED            (rejected: FAILED)
 * WITHDRAWAL  PENDING --debit---> COMPLETED            (rejected: FAILED)
 * TRANSFER    PENDING --debit---> DEBITED              (rejected: FAILED)
 *             DEBITED --credit--> COMPLETED            (rejected: COMPENSATING)
 *             COMPENSATING --refund--> COMPENSATED     (rejected: REVERSAL_FAILED)
 * </pre>
 *
 * Rules that keep money safe:
 * <ul>
 *   <li>No database transaction is held open during a remote call.</li>
 *   <li>The new state is saved after every step, so a crash loses at most the step in flight.</li>
 *   <li>Every step sends the same ledger reference each time, so repeating a step after a
 *       crash or timeout can't move money twice.</li>
 *   <li>If account-service doesn't answer, the transaction is left where it is and
 *       {@link TransactionRecoveryJob} continues it later.</li>
 * </ul>
 */
@Component
public class TransactionProcessor {

    private static final Logger log = LoggerFactory.getLogger(TransactionProcessor.class);

    static final String DEBIT = "DEBIT";
    static final String CREDIT = "CREDIT";
    static final String REFUND = "REFUND";

    private final TransactionRepository repository;
    private final TransactionStore store;
    private final AccountGateway accounts;

    public TransactionProcessor(TransactionRepository repository, TransactionStore store, AccountGateway accounts) {
        this.repository = repository;
        this.store = store;
        this.accounts = accounts;
    }

    public Transaction process(Long transactionId) {
        Transaction tx = load(transactionId);
        while (!tx.getStatus().isTerminal()) {
            try {
                advance(tx);
            } catch (AccountServiceUnavailableException | CallNotPermittedException e) {
                log.warn("Transaction {} paused at {}: account-service unavailable ({})",
                        tx.getReference(), tx.getStatus(), e.getMessage());
                return tx;
            }
            try {
                tx = store.save(tx);
            } catch (OptimisticLockingFailureException e) {
                // Someone else (e.g. the recovery job) moved it on at the same time.
                // Our step was idempotent, so just reload and carry on from their state.
                tx = load(transactionId);
            }
        }
        return tx;
    }

    private void advance(Transaction tx) {
        switch (tx.getStatus()) {
            case PENDING -> advancePending(tx);
            case DEBITED -> {
                try {
                    accounts.credit(tx.getToAccountNumber(), tx.getAmount(), tx.ledgerReference(CREDIT));
                    tx.markCompleted();
                } catch (AccountRejectedException rejected) {
                    log.info("Transfer {} credit rejected ({}), refunding sender", tx.getReference(), rejected.getMessage());
                    tx.startCompensation(rejected.getMessage());
                }
            }
            case COMPENSATING -> {
                try {
                    accounts.credit(tx.getFromAccountNumber(), tx.getAmount(), tx.ledgerReference(REFUND));
                    tx.markCompensated();
                } catch (AccountRejectedException rejected) {
                    log.error("Transfer {} refund rejected ({}): needs manual review",
                            tx.getReference(), rejected.getMessage());
                    tx.markReversalFailed(rejected.getMessage());
                }
            }
            default -> throw new IllegalStateException("Nothing to do for status " + tx.getStatus());
        }
    }

    private void advancePending(Transaction tx) {
        try {
            switch (tx.getType()) {
                case DEPOSIT -> {
                    accounts.credit(tx.getToAccountNumber(), tx.getAmount(), tx.ledgerReference(CREDIT));
                    tx.markCompleted();
                }
                case WITHDRAWAL -> {
                    accounts.debit(tx.getFromAccountNumber(), tx.getAmount(), tx.ledgerReference(DEBIT));
                    tx.markCompleted();
                }
                case TRANSFER -> {
                    accounts.debit(tx.getFromAccountNumber(), tx.getAmount(), tx.ledgerReference(DEBIT));
                    tx.markDebited();
                }
            }
        } catch (AccountRejectedException rejected) {
            tx.markFailed(rejected.getMessage());
        }
    }

    private Transaction load(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No transaction with id " + id));
    }
}
