package com.nikhil.banking.transaction.outbox;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "transactions.outbox")
public record OutboxProperties(
        boolean enabled,
        @NotBlank String topic,
        @NotNull Duration interval,
        @NotNull Duration sendTimeout
) {
}
