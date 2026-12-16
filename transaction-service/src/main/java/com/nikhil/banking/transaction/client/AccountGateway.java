package com.nikhil.banking.transaction.client;

import feign.FeignException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.function.Supplier;

/**
 * The only way this service talks to account-service.
 * <p>
 * Each call is wrapped (outermost first) in:
 * <ol>
 *   <li><b>Retry</b>: up to 3 attempts with exponential backoff, only when there was no
 *       proper answer. Safe because debits and credits carry idempotent references.</li>
 *   <li><b>Circuit breaker</b>: if at least half of the last 10 calls got no answer, stop
 *       calling for 10 seconds and fail fast instead of piling up waiting requests.</li>
 * </ol>
 * A definite "no" ({@link AccountRejectedException}) is neither retried nor counted as a failure.
 * Policies are in config-repo/transaction-service.yml under resilience4j.
 */
@Component
public class AccountGateway {

    private static final String ACCOUNT_SERVICE = "accountService";

    private final AccountClient client;

    public AccountGateway(AccountClient client) {
        this.client = client;
    }

    @Retry(name = ACCOUNT_SERVICE)
    @CircuitBreaker(name = ACCOUNT_SERVICE)
    public AccountInfo describe(String accountNumber) {
        return call(() -> client.describe(accountNumber));
    }

    @Retry(name = ACCOUNT_SERVICE)
    @CircuitBreaker(name = ACCOUNT_SERVICE)
    public BalanceChangeResult debit(String accountNumber, BigDecimal amount, String reference) {
        return call(() -> client.debit(accountNumber, new BalanceChange(amount, reference)));
    }

    @Retry(name = ACCOUNT_SERVICE)
    @CircuitBreaker(name = ACCOUNT_SERVICE)
    public BalanceChangeResult credit(String accountNumber, BigDecimal amount, String reference) {
        return call(() -> client.credit(accountNumber, new BalanceChange(amount, reference)));
    }

    private static <T> T call(Supplier<T> request) {
        try {
            return request.get();
        } catch (AccountRejectedException | AccountServiceUnavailableException e) {
            throw e;
        } catch (FeignException e) {
            // Timeouts, connection refused, no instance in Eureka...
            throw new AccountServiceUnavailableException("account-service did not answer: " + e.getMessage(), e);
        }
    }
}
