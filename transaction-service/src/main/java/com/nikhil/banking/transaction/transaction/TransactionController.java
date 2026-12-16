package com.nikhil.banking.transaction.transaction;

import com.nikhil.banking.transaction.security.AuthenticatedUser;
import com.nikhil.banking.transaction.transaction.MoneyRequests.DepositRequest;
import com.nikhil.banking.transaction.transaction.MoneyRequests.TransferRequest;
import com.nikhil.banking.transaction.transaction.MoneyRequests.WithdrawalRequest;
import jakarta.validation.Valid;
import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Money operations. Every POST needs an Idempotency-Key header: sending the same
 * request again with the same key returns the original result instead of moving
 * money twice (e.g. after a timeout or a double click).
 * <p>
 * Response codes: 201 completed, 202 still in progress (account-service is
 * unavailable; it will be finished automatically), 422 failed or reversed.
 */
@RestController
@RequestMapping("/api/transactions")
public class TransactionController {

    static final String IDEMPOTENCY_KEY = "Idempotency-Key";

    private final TransactionService service;

    public TransactionController(TransactionService service) {
        this.service = service;
    }

    @PostMapping("/deposits")
    public ResponseEntity<Object> deposit(@AuthenticationPrincipal AuthenticatedUser user,
                                          @RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
                                          @Valid @RequestBody DepositRequest request) {
        return toResponse(service.deposit(user, idempotencyKey, request));
    }

    @PostMapping("/withdrawals")
    public ResponseEntity<Object> withdraw(@AuthenticationPrincipal AuthenticatedUser user,
                                           @RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
                                           @Valid @RequestBody WithdrawalRequest request) {
        return toResponse(service.withdraw(user, idempotencyKey, request));
    }

    @PostMapping("/transfers")
    public ResponseEntity<Object> transfer(@AuthenticationPrincipal AuthenticatedUser user,
                                           @RequestHeader(IDEMPOTENCY_KEY) String idempotencyKey,
                                           @Valid @RequestBody TransferRequest request) {
        return toResponse(service.transfer(user, idempotencyKey, request));
    }

    @GetMapping("/{reference}")
    public TransactionResponse get(@AuthenticationPrincipal AuthenticatedUser user,
                                   @PathVariable String reference) {
        return service.get(user, reference);
    }

    @GetMapping
    public PagedModel<TransactionResponse> history(@AuthenticationPrincipal AuthenticatedUser user,
                                                   @RequestParam String accountNumber,
                                                   @RequestParam(defaultValue = "0") int page,
                                                   @RequestParam(defaultValue = "20") int size) {
        return new PagedModel<>(service.history(user, accountNumber, page, size));
    }

    private static ResponseEntity<Object> toResponse(TransactionResponse tx) {
        return switch (tx.status()) {
            case COMPLETED -> ResponseEntity.status(HttpStatus.CREATED).body(tx);
            case PENDING, DEBITED, COMPENSATING -> ResponseEntity.status(HttpStatus.ACCEPTED).body(tx);
            case FAILED, COMPENSATED, REVERSAL_FAILED -> {
                ProblemDetail problem = ProblemDetail.forStatusAndDetail(
                        HttpStatus.UNPROCESSABLE_ENTITY, tx.failureReason());
                problem.setTitle(tx.status() == TransactionStatus.FAILED ? "Transaction failed" : "Transaction reversed");
                problem.setProperty("transaction", tx);
                yield ResponseEntity.unprocessableEntity().body(problem);
            }
        };
    }
}
