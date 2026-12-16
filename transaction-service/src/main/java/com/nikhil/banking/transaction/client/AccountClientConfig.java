package com.nikhil.banking.transaction.client;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import feign.RequestInterceptor;
import feign.Response;
import feign.codec.ErrorDecoder;
import org.springframework.context.annotation.Bean;

import java.io.IOException;
import java.io.InputStream;

/**
 * Feign settings for {@link AccountClient} only (deliberately not a @Configuration,
 * so it doesn't apply to other Feign clients).
 */
public class AccountClientConfig {

    static final String API_KEY_HEADER = "X-Internal-Api-Key";

    @Bean
    RequestInterceptor internalApiKeyInterceptor(InternalApiProperties properties) {
        return template -> template.header(API_KEY_HEADER, properties.apiKey());
    }

    /** Sorts error responses into "definite no" (4xx) and "no proper answer" (everything else). */
    @Bean
    ErrorDecoder accountErrorDecoder(ObjectMapper objectMapper) {
        return (methodKey, response) -> {
            int status = response.status();
            if (status >= 400 && status < 500 && status != 401 && status != 403 && status != 429) {
                return new AccountRejectedException(status, detail(objectMapper, response));
            }
            return new AccountServiceUnavailableException(
                    "account-service returned " + status + " for " + methodKey, null);
        };
    }

    private static String detail(ObjectMapper objectMapper, Response response) {
        if (response.body() == null) {
            return "Rejected by account-service (" + response.status() + ")";
        }
        try (InputStream body = response.body().asInputStream()) {
            JsonNode json = objectMapper.readTree(body);
            JsonNode detail = json == null ? null : json.get("detail");
            return detail != null ? detail.asText() : "Rejected by account-service (" + response.status() + ")";
        } catch (IOException e) {
            return "Rejected by account-service (" + response.status() + ")";
        }
    }
}
