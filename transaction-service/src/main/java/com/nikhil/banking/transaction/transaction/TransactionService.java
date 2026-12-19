package com.nikhil.banking.transaction.transaction;

import com.nikhil.banking.transaction.client.AccountGateway;
import com.nikhil.banking.transaction.client.AccountInfo;
import com.nikhil.banking.transaction.client.AccountRejectedException;
import com.nikhil.banking.transaction.error.IdempotencyKeyReusedException;
import com.nikhil.banking.transaction.error.InvalidTransactionException;
import com.nikhil.banking.transaction.error.NotFoundException;
import com.nikhil.banking.transaction.security.AuthenticatedUser;
import com.nikhil.banking.transaction.transaction.MoneyRequests.DepositRequest;
import com.nikhil.banking.transaction.transaction.MoneyRequests.TransferRequest;
import com.nikhil.banking.transaction.transaction.MoneyRequests.WithdrawalRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Entry point for money operations. Checks who is asking and whether they may,
 * records the transaction, then hands it to the {@link TransactionProcessor}.
 */
@Service
public class TransactionService {

    private static final Pattern IDEMPOTENCY_KEY = Pattern.compile("^[A-Za-z0-9_-]{1,64}$");
    private static final int MAX_PAGE_SIZE = 100;

    private final TransactionRepository repository;
    private final TransactionProcessor processor;
    private final AccountGateway accounts;
    private final TransactionProperties properties;

    public TransactionService(TransactionRepository repository,
                              TransactionProcessor processor,
                              AccountGateway accounts,
                              TransactionProperties properties) {
        this.repository = repository;
        this.processor = processor;
        this.accounts = accounts;
        this.properties = properties;
    }

    public TransactionResponse deposit(AuthenticatedUser user, String idempotencyKey, DepositRequest request) {
        String hash = hash(TransactionType.DEPOSIT, null, request.accountNumber(), request.amount());
        Optional<Transaction> replay = findReplay(user, idempotencyKey, hash);
        if (replay.isPresent()) {
            return TransactionResponse.from(replay.get());
        }
        checkAmount(request.amount());
        AccountInfo account = ownedAccount(user, request.accountNumber());

        return start(new Transaction(TransactionType.DEPOSIT, null, account.accountNumber(), account.ownerId(),
                request.amount(), account.currency(), user.userId(), idempotencyKey, hash));
    }

    public TransactionResponse withdraw(AuthenticatedUser user, String idempotencyKey, WithdrawalRequest request) {
        String hash = hash(TransactionType.WITHDRAWAL, request.accountNumber(), null, request.amount());
        Optional<Transaction> replay = findReplay(user, idempotencyKey, hash);
        if (replay.isPresent()) {
            return TransactionResponse.from(replay.get());
        }
        checkAmount(request.amount());
        AccountInfo account = ownedAccount(user, request.accountNumber());

        return start(new Transaction(TransactionType.WITHDRAWAL, account.accountNumber(), null, null,
                request.amount(), account.currency(), user.userId(), idempotencyKey, hash));
    }

    public TransactionResponse transfer(AuthenticatedUser user, String idempotencyKey, TransferRequest request) {
        String hash = hash(TransactionType.TRANSFER, request.fromAccountNumber(), request.toAccountNumber(),
                request.amount());
        Optional<Transaction> replay = findReplay(user, idempotencyKey, hash);
        if (replay.isPresent()) {
            return TransactionResponse.from(replay.get());
        }
        checkAmount(request.amount());
        if (request.fromAccountNumber().equals(request.toAccountNumber())) {
            throw new InvalidTransactionException("Cannot transfer to the same account");
        }
        // The sender must be the caller's own account; the receiver can be anyone's.
        AccountInfo from = ownedAccount(user, request.fromAccountNumber());
        AccountInfo to = existingAccount(request.toAccountNumber());
        if (!from.currency().equals(to.currency())) {
            throw new InvalidTransactionException("Accounts use different currencies");
        }

        return start(new Transaction(TransactionType.TRANSFER, from.accountNumber(), to.accountNumber(), to.ownerId(),
                request.amount(), from.currency(), user.userId(), idempotencyKey, hash));
    }

    public TransactionResponse get(AuthenticatedUser user, String reference) {
        return repository.findByReference(reference)
                .filter(tx -> tx.getInitiatedBy().equals(user.userId()))
                .map(TransactionResponse::from)
                .orElseThrow(() -> new NotFoundException("Transaction not found: " + reference));
    }

    /** History of one of the caller's accounts, newest first, including transfers received from others. */
    public Page<TransactionResponse> history(AuthenticatedUser user, String accountNumber, int page, int size) {
        ownedAccount(user, accountNumber);
        PageRequest pageRequest = PageRequest.of(Math.max(page, 0), Math.clamp(size, 1, MAX_PAGE_SIZE));
        return repository.findByAccount(accountNumber, pageRequest).map(TransactionResponse::from);
    }

    // ---- helpers ----

    private TransactionResponse start(Transaction tx) {
        Transaction saved;
        try {
            saved = repository.saveAndFlush(tx);
        } catch (DataIntegrityViolationException duplicate) {
            // The same Idempotency-Key arrived twice at the same moment; the other request won.
            return findReplay(tx.getInitiatedBy(), tx.getIdempotencyKey(), tx.getRequestHash())
                    .map(TransactionResponse::from)
                    .orElseThrow(() -> duplicate);
        }
        return TransactionResponse.from(processor.process(saved.getId()));
    }

    private Optional<Transaction> findReplay(AuthenticatedUser user, String key, String hash) {
        if (key == null || !IDEMPOTENCY_KEY.matcher(key).matches()) {
            throw new InvalidTransactionException(
                    "Idempotency-Key header must be 1-64 letters, digits, '_' or '-'");
        }
        return findReplay(user.userId(), key, hash);
    }

    private Optional<Transaction> findReplay(Long userId, String key, String hash) {
        Optional<Transaction> existing = repository.findByInitiatedByAndIdempotencyKey(userId, key);
        if (existing.isPresent() && !existing.get().getRequestHash().equals(hash)) {
            throw new IdempotencyKeyReusedException(key);
        }
        return existing;
    }

    private void checkAmount(BigDecimal amount) {
        if (amount.compareTo(properties.maxAmount()) > 0) {
            throw new InvalidTransactionException("Amount exceeds the per-transaction limit of " + properties.maxAmount());
        }
    }

    private AccountInfo ownedAccount(AuthenticatedUser user, String accountNumber) {
        AccountInfo account = existingAccount(accountNumber);
        if (!account.isOwnedBy(user.userId())) {
            throw new NotFoundException("Account not found: " + accountNumber);
        }
        return account;
    }

    private AccountInfo existingAccount(String accountNumber) {
        try {
            return accounts.describe(accountNumber);
        } catch (AccountRejectedException e) {
            if (e.isNotFound()) {
                throw new NotFoundException("Account not found: " + accountNumber);
            }
            throw e;
        }
    }

    private static String hash(TransactionType type, String from, String to, BigDecimal amount) {
        String canonical = type + "|" + from + "|" + to + "|" + amount.stripTrailingZeros().toPlainString();
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
