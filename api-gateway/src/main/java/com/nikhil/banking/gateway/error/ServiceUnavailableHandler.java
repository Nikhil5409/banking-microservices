package com.nikhil.banking.gateway.error;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.reactive.error.ErrorWebExceptionHandler;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.net.ConnectException;
import java.nio.charset.StandardCharsets;

/**
 * Answers 503 when a service can't be reached. This happens for a short time after a service
 * stops, because Eureka still lists its address. Without this, the client would get a 500,
 * which wrongly suggests a bug instead of "try again shortly".
 */
@Component
@Order(-2) // before Spring Boot's default handler (-1)
public class ServiceUnavailableHandler implements ErrorWebExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ServiceUnavailableHandler.class);

    private static final byte[] BODY = """
            {"type":"about:blank","title":"Service Unavailable","status":503,\
            "detail":"The service is temporarily unavailable; please retry shortly"}"""
            .getBytes(StandardCharsets.UTF_8);

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();
        // Includes Netty's "connection refused" and "connection timed out".
        if (!(ex instanceof ConnectException) || response.isCommitted()) {
            return Mono.error(ex);
        }
        log.warn("{} {} failed: {}", exchange.getRequest().getMethod(),
                exchange.getRequest().getPath(), ex.getMessage());
        response.setStatusCode(HttpStatus.SERVICE_UNAVAILABLE);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        response.getHeaders().set(HttpHeaders.RETRY_AFTER, "10");
        return response.writeWith(Mono.just(response.bufferFactory().wrap(BODY)));
    }
}
