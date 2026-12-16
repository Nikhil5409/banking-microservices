package com.nikhil.banking.transaction.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

/**
 * Declarative HTTP client for account-service's internal endpoints.
 * "account-service" is resolved through Eureka and load-balanced.
 * Don't call this directly: go through {@link AccountGateway}, which adds
 * the circuit breaker and retries.
 */
@FeignClient(name = "account-service", path = "/api/accounts/internal", configuration = AccountClientConfig.class)
public interface AccountClient {

    @GetMapping("/{accountNumber}")
    AccountInfo describe(@PathVariable("accountNumber") String accountNumber);

    @PostMapping("/{accountNumber}/debit")
    BalanceChangeResult debit(@PathVariable("accountNumber") String accountNumber, @RequestBody BalanceChange change);

    @PostMapping("/{accountNumber}/credit")
    BalanceChangeResult credit(@PathVariable("accountNumber") String accountNumber, @RequestBody BalanceChange change);
}
