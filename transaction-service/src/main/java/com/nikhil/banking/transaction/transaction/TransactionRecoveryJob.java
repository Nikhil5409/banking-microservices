package com.nikhil.banking.transaction.transaction;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;

/**
 * Finishes transactions that were left half-way, for example because
 * account-service was down or this service restarted in the middle of a transfer.
 * It simply asks the {@link TransactionProcessor} to continue them; that is safe
 * because every step is idempotent.
 */
@Configuration
@EnableScheduling
@ConditionalOnProperty(prefix = "transactions.recovery", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TransactionRecoveryJob {

    private static final Logger log = LoggerFactory.getLogger(TransactionRecoveryJob.class);

    private static final EnumSet<TransactionStatus> IN_PROGRESS = EnumSet.of(
            TransactionStatus.PENDING, TransactionStatus.DEBITED, TransactionStatus.COMPENSATING);

    private final TransactionRepository repository;
    private final TransactionProcessor processor;
    private final TransactionProperties properties;

    public TransactionRecoveryJob(TransactionRepository repository,
                                  TransactionProcessor processor,
                                  TransactionProperties properties) {
        this.repository = repository;
        this.processor = processor;
        this.properties = properties;
    }

    @Scheduled(fixedDelayString = "${transactions.recovery.interval}")
    public void recoverStuckTransactions() {
        LocalDateTime cutoff = LocalDateTime.now().minus(properties.recovery().stuckAfter());
        List<Transaction> stuck = repository.findTop50ByStatusInAndUpdatedAtBeforeOrderByUpdatedAtAsc(IN_PROGRESS, cutoff);
        if (stuck.isEmpty()) {
            return;
        }
        log.info("Recovering {} unfinished transaction(s)", stuck.size());
        for (Transaction tx : stuck) {
            try {
                Transaction result = processor.process(tx.getId());
                log.info("Transaction {}: {} -> {}", tx.getReference(), tx.getStatus(), result.getStatus());
            } catch (RuntimeException e) {
                log.error("Could not recover transaction {}", tx.getReference(), e);
            }
        }
    }
}
