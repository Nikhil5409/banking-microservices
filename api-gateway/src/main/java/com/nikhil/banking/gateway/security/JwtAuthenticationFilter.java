package com.nikhil.banking.gateway.security;

import io.jsonwebtoken.JwtException;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpRequest;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.Set;

/**
 * Runs before every routed request.
 * <ol>
 *   <li>Removes any X-User-* headers the client sent, so nobody can pretend to be another user.</li>
 *   <li>Blocks internal endpoints (service-to-service only) from the outside.</li>
 *   <li>Lets public endpoints (register, login) through.</li>
 *   <li>Everything else needs a valid Bearer token; the verified user is forwarded
 *       to the service as X-User-Id, X-User-Name and X-User-Role.</li>
 * </ol>
 */
@Component
public class JwtAuthenticationFilter implements GlobalFilter, Ordered {

    public static final String USER_ID_HEADER = "X-User-Id";
    public static final String USERNAME_HEADER = "X-User-Name";
    public static final String ROLE_HEADER = "X-User-Role";

    private static final Set<String> PUBLIC_POST_PATHS = Set.of(
            "/api/auth/register",
            "/api/auth/login");

    private static final String BEARER_PREFIX = "Bearer ";

    private final JwtValidator jwtValidator;

    public JwtAuthenticationFilter(JwtValidator jwtValidator) {
        this.jwtValidator = jwtValidator;
    }

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        ServerHttpRequest request = exchange.getRequest().mutate()
                .headers(headers -> {
                    headers.remove(USER_ID_HEADER);
                    headers.remove(USERNAME_HEADER);
                    headers.remove(ROLE_HEADER);
                })
                .build();
        String path = request.getPath().value();

        if (path.contains("/internal/")) {
            return reject(exchange, HttpStatus.FORBIDDEN, "Internal endpoint");
        }
        if (isPublic(request.getMethod(), path)) {
            return chain.filter(exchange.mutate().request(request).build());
        }

        String authHeader = request.getHeaders().getFirst(HttpHeaders.AUTHORIZATION);
        if (authHeader == null || !authHeader.startsWith(BEARER_PREFIX)) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "Missing bearer token");
        }

        AuthenticatedUser user;
        try {
            user = jwtValidator.validate(authHeader.substring(BEARER_PREFIX.length()));
        } catch (JwtException | IllegalArgumentException e) {
            return reject(exchange, HttpStatus.UNAUTHORIZED, "Invalid or expired token");
        }

        ServerHttpRequest authenticated = request.mutate()
                .header(USER_ID_HEADER, String.valueOf(user.userId()))
                .header(USERNAME_HEADER, user.username())
                .header(ROLE_HEADER, user.role())
                .build();
        return chain.filter(exchange.mutate().request(authenticated).build());
    }

    private boolean isPublic(HttpMethod method, String path) {
        // CORS preflight requests never carry tokens.
        return HttpMethod.OPTIONS.equals(method)
                || (HttpMethod.POST.equals(method) && PUBLIC_POST_PATHS.contains(path));
    }

    private Mono<Void> reject(ServerWebExchange exchange, HttpStatus status, String detail) {
        ServerHttpResponse response = exchange.getResponse();
        response.setStatusCode(status);
        response.getHeaders().setContentType(MediaType.APPLICATION_PROBLEM_JSON);
        if (status == HttpStatus.UNAUTHORIZED) {
            response.getHeaders().set(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
        String body = """
                {"type":"about:blank","title":"%s","status":%d,"detail":"%s"}"""
                .formatted(status.getReasonPhrase(), status.value(), detail);
        return response.writeWith(Mono.just(
                response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8))));
    }

    @Override
    public int getOrder() {
        // Run before routing and load-balancing filters.
        return Ordered.HIGHEST_PRECEDENCE;
    }
}
