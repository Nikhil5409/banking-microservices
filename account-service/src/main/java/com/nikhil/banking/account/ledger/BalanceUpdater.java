package com.nikhil.banking.account.ledger;

import com.nikhil.banking.account.account.Account;
import com.nikhil.banking.account.account.AccountRepository;
import com.nikhil.banking.account.error.AccountNotFoundException;
import com.nikhil.banking.account.error.IdempotencyConflictException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;

/**
 * Applies ONE attempt of a debit or credit in its own database transaction.
 * Retrying after an optimistic-locking conflict is done by {@link LedgerService},
 * because a retry needs a fresh transaction that re-reads the account.
 */
@Component
class BalanceUpdater {

    private final AccountRepository accountRepository;
    private final LedgerEntryRepository ledgerEntryRepository;

    BalanceUpdater(AccountRepository accountRepository, LedgerEntryRepository ledgerEntryRepository) {
        this.accountRepository = accountRepository;
        this.ledgerEntryRepository = ledgerEntryRepository;
    }

    @Transactional
    public BalanceUpdateResponse apply(String accountNumber, EntryType type, BalanceUpdateRequest request) {
        Account account = accountRepository.findByAccountNumber(accountNumber)
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));

        Optional<LedgerEntry> existing = ledgerEntryRepository.findByReference(request.reference());
        if (existing.isPresent()) {
            return replay(existing.get(), account, type, request);
        }

        if (type == EntryType.DEBIT) {
            account.debit(request.amount());
        } else {
            account.credit(request.amount());
        }
        // Flush now so a version conflict surfaces here, inside this attempt.
        accountRepository.saveAndFlush(account);

        LedgerEntry entry = ledgerEntryRepository.saveAndFlush(new LedgerEntry(
                account.getId(), request.reference(), type, request.amount(), account.getBalance()));

        return new BalanceUpdateResponse(
                accountNumber, entry.getReference(), type, entry.getAmount(), entry.getBalanceAfter(), false);
    }

    private BalanceUpdateResponse replay(LedgerEntry entry, Account account, EntryType type,
                                         BalanceUpdateRequest request) {
        boolean sameChange = entry.getAccountId().equals(account.getId())
                && entry.getType() == type
                && entry.getAmount().compareTo(request.amount()) == 0;
        if (!sameChange) {
            throw new IdempotencyConflictException(request.reference());
        }
        return new BalanceUpdateResponse(
                account.getAccountNumber(), entry.getReference(), type, entry.getAmount(),
                entry.getBalanceAfter(), true);
    }
}
