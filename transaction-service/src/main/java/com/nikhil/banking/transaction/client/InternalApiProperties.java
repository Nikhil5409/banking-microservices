package com.nikhil.banking.transaction.client;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "security.internal")
public record InternalApiProperties(
        @NotBlank @Size(min = 32, message = "must be at least 32 characters") String apiKey
) {
}
