package com.nikhil.banking.account.account;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "accounts")
public record AccountProperties(
        @Min(1) int maxPerUser,
        @Min(1) int balanceUpdateAttempts
) {
}
