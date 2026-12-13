package com.nikhil.banking.account.ledger;

import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Service-to-service endpoints (e.g. for transaction-service).
 * Protected by the internal API key and blocked at the gateway, so end users can't call them.
 */
@RestController
@RequestMapping("/api/accounts/internal")
public class InternalAccountController {

    private final LedgerService ledgerService;

    public InternalAccountController(LedgerService ledgerService) {
        this.ledgerService = ledgerService;
    }

    @GetMapping("/{accountNumber}")
    public InternalAccountResponse describe(@PathVariable String accountNumber) {
        return ledgerService.describe(accountNumber);
    }

    @PostMapping("/{accountNumber}/debit")
    public BalanceUpdateResponse debit(@PathVariable String accountNumber,
                                       @Valid @RequestBody BalanceUpdateRequest request) {
        return ledgerService.debit(accountNumber, request);
    }

    @PostMapping("/{accountNumber}/credit")
    public BalanceUpdateResponse credit(@PathVariable String accountNumber,
                                        @Valid @RequestBody BalanceUpdateRequest request) {
        return ledgerService.credit(accountNumber, request);
    }
}
