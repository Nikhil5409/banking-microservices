package com.nikhil.banking.account.account;

import com.nikhil.banking.account.security.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** Customer-facing endpoints. The caller always comes from the validated JWT, never from the request body. */
@RestController
@RequestMapping("/api/accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {
        this.accountService = accountService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public AccountResponse open(@AuthenticationPrincipal AuthenticatedUser user,
                                @Valid @RequestBody CreateAccountRequest request) {
        return accountService.open(user, request);
    }

    @GetMapping
    public List<AccountResponse> listMine(@AuthenticationPrincipal AuthenticatedUser user) {
        return accountService.listMine(user);
    }

    @GetMapping("/{accountNumber}")
    public AccountResponse getMine(@AuthenticationPrincipal AuthenticatedUser user,
                                   @PathVariable String accountNumber) {
        return accountService.getMine(user, accountNumber);
    }

    @PostMapping("/{accountNumber}/freeze")
    public AccountResponse freeze(@AuthenticationPrincipal AuthenticatedUser user,
                                  @PathVariable String accountNumber) {
        return accountService.freeze(user, accountNumber);
    }

    @PostMapping("/{accountNumber}/unfreeze")
    public AccountResponse unfreeze(@AuthenticationPrincipal AuthenticatedUser user,
                                    @PathVariable String accountNumber) {
        return accountService.unfreeze(user, accountNumber);
    }
}
