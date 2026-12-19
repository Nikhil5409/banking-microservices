package com.nikhil.banking.notification.event;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Validated
@ConfigurationProperties(prefix = "notifications")
public record EventProperties(
        @NotBlank String topic,
        @NotBlank String deadLetterTopic,
        @Valid @NotNull Retry retry
) {
    public record Retry(
            @PositiveOrZero int maxRetries,
            @NotNull Duration initialInterval,
            double multiplier,
            @NotNull Duration maxInterval
    ) {
    }
}
