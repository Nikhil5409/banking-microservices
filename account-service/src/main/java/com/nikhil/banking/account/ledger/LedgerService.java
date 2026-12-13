package com.nikhil.banking.account.ledger;

import com.nikhil.banking.account.account.AccountProperties;
import com.nikhil.banking.account.account.AccountRepository;
import com.nikhil.banking.account.error.AccountNotFoundException;
import com.nikhil.banking.account.error.ConcurrentUpdateException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.concurrent.ThreadLocalRandom;

/**
 * Debits and credits requested by other services.
 * <p>
 * If two requests change the same account at the same moment, optimistic locking
 * makes one of them fail. That one is retried a few times with a short random
 * pause, re-reading the latest balance each time. A clash on the same reference
 * (the same request arriving twice at once) is retried too: the retry then
 * finds the saved entry and returns it as a replay.
 */
@Service
public class LedgerService {

    private static final Logger log = LoggerFactory.getLogger(LedgerService.class);

    private final BalanceUpdater balanceUpdater;
    private final AccountRepository accountRepository;
    private final int maxAttempts;

    public LedgerService(BalanceUpdater balanceUpdater,
                         AccountRepository accountRepository,
                         AccountProperties properties) {
        this.balanceUpdater = balanceUpdater;
        this.accountRepository = accountRepository;
        this.maxAttempts = properties.balanceUpdateAttempts();
    }

    public BalanceUpdateResponse debit(String accountNumber, BalanceUpdateRequest request) {
        return applyWithRetry(accountNumber, EntryType.DEBIT, request);
    }

    public BalanceUpdateResponse credit(String accountNumber, BalanceUpdateRequest request) {
        return applyWithRetry(accountNumber, EntryType.CREDIT, request);
    }

    @Transactional(readOnly = true)
    public InternalAccountResponse describe(String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber)
                .map(InternalAccountResponse::from)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }

    private BalanceUpdateResponse applyWithRetry(String accountNumber, EntryType type, BalanceUpdateRequest request) {
        for (int attempt = 1; ; attempt++) {
            try {
                return balanceUpdater.apply(accountNumber, type, request);
            } catch (OptimisticLockingFailureException | DataIntegrityViolationException conflict) {
                if (attempt >= maxAttempts) {
                    log.warn("{} {} on {} failed after {} attempts", type, request.reference(), accountNumber, attempt);
                    throw new ConcurrentUpdateException(accountNumber, attempt);
                }
                log.debug("Conflict on {} (attempt {}), retrying", accountNumber, attempt);
                pauseBeforeRetry(attempt);
            }
        }
    }

    private static void pauseBeforeRetry(int attempt) {
        try {
            // Random jitter so competing requests don't retry in lockstep.
            Thread.sleep(ThreadLocalRandom.current().nextLong(5, 20L * attempt));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while retrying a balance update", e);
        }
    }
}
