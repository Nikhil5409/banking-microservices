package com.nikhil.banking.account.account;

import com.nikhil.banking.account.error.AccountLimitReachedException;
import com.nikhil.banking.account.error.AccountNotFoundException;
import com.nikhil.banking.account.security.AuthenticatedUser;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Operations a customer performs on their own accounts.
 * Every lookup is scoped to the caller: someone else's account is reported
 * as "not found", never as "forbidden", so account numbers can't be probed.
 */
@Service
public class AccountService {

    private static final String DEFAULT_CURRENCY = "INR";
    private static final int MAX_NUMBER_ATTEMPTS = 5;

    private final AccountRepository accountRepository;
    private final AccountNumberGenerator numberGenerator;
    private final AccountProperties properties;

    public AccountService(AccountRepository accountRepository,
                          AccountNumberGenerator numberGenerator,
                          AccountProperties properties) {
        this.accountRepository = accountRepository;
        this.numberGenerator = numberGenerator;
        this.properties = properties;
    }

    @Transactional
    public AccountResponse open(AuthenticatedUser user, CreateAccountRequest request) {
        long openAccounts = accountRepository.countByOwnerIdAndStatusNot(user.userId(), AccountStatus.CLOSED);
        if (openAccounts >= properties.maxPerUser()) {
            throw new AccountLimitReachedException(properties.maxPerUser());
        }

        Account account = new Account(
                uniqueAccountNumber(), user.userId(), user.username(), request.type(), DEFAULT_CURRENCY);
        return AccountResponse.from(accountRepository.save(account));
    }

    @Transactional(readOnly = true)
    public List<AccountResponse> listMine(AuthenticatedUser user) {
        return accountRepository.findByOwnerIdOrderByCreatedAtAsc(user.userId()).stream()
                .map(AccountResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public AccountResponse getMine(AuthenticatedUser user, String accountNumber) {
        return AccountResponse.from(findOwned(user, accountNumber));
    }

    @Transactional
    public AccountResponse freeze(AuthenticatedUser user, String accountNumber) {
        Account account = findOwned(user, accountNumber);
        account.freeze();
        return AccountResponse.from(account);
    }

    @Transactional
    public AccountResponse unfreeze(AuthenticatedUser user, String accountNumber) {
        Account account = findOwned(user, accountNumber);
        account.unfreeze();
        return AccountResponse.from(account);
    }

    private Account findOwned(AuthenticatedUser user, String accountNumber) {
        return accountRepository.findByAccountNumber(accountNumber)
                .filter(account -> account.isOwnedBy(user.userId()))
                .orElseThrow(() -> new AccountNotFoundException(accountNumber));
    }

    private String uniqueAccountNumber() {
        for (int attempt = 0; attempt < MAX_NUMBER_ATTEMPTS; attempt++) {
            String candidate = numberGenerator.next();
            if (!accountRepository.existsByAccountNumber(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Could not generate a unique account number");
    }
}
