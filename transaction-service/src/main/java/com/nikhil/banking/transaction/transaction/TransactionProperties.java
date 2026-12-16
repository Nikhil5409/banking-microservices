package com.nikhil.banking.transaction.transaction;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.math.BigDecimal;
import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "transactions")
public record TransactionProperties(
        @Valid @NotNull Recovery recovery,
        @NotNull @Positive BigDecimal maxAmount
) {
    public record Recovery(
            boolean enabled,
            @NotNull Duration interval,
            @NotNull Duration stuckAfter
    ) {
    }
}
