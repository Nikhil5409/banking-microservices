package com.nikhil.banking.gateway.security;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;

/**
 * Starts the real gateway in front of a tiny fake backend that echoes back
 * the identity headers it received, so we can see exactly what a service gets.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewaySecurityIntegrationTest {

    private static final HttpServer backend = startEchoBackend();

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void routeEverythingToBackend(DynamicPropertyRegistry registry) {
        String prefix = "spring.cloud.gateway.server.webflux.routes[0].";
        registry.add(prefix + "id", () -> "backend");
        registry.add(prefix + "uri", () -> "http://localhost:" + backend.getAddress().getPort());
        registry.add(prefix + "predicates[0]", () -> "Path=/api/**");
    }

    @AfterAll
    static void stopBackend() {
        backend.stop(0);
    }

    @Test
    void loginIsPublic() {
        client.post().uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void protectedRouteWithoutTokenReturns401() {
        client.get().uri("/api/accounts/me")
                .exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().valueEquals(HttpHeaders.WWW_AUTHENTICATE, "Bearer")
                .expectBody().jsonPath("$.detail").isEqualTo("Missing bearer token");
    }

    @Test
    void invalidAndExpiredTokensReturn401() {
        for (String token : new String[]{"not-a-jwt", TestTokens.expired(), TestTokens.signedWithOtherKey()}) {
            client.get().uri("/api/accounts/me")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + token)
                    .exchange()
                    .expectStatus().isUnauthorized();
        }
    }

    @Test
    void validTokenForwardsVerifiedUserToService() {
        client.get().uri("/api/accounts/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokens.valid(42, "nikhil", "CUSTOMER"))
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.id").isEqualTo("42")
                .jsonPath("$.name").isEqualTo("nikhil")
                .jsonPath("$.role").isEqualTo("CUSTOMER");
    }

    @Test
    void spoofedIdentityHeadersAreReplacedWithTokenValues() {
        client.get().uri("/api/accounts/me")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokens.valid(42, "nikhil", "CUSTOMER"))
                .header("X-User-Name", "admin")
                .header("X-User-Role", "ADMIN")
                .exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.name").isEqualTo("nikhil")
                .jsonPath("$.role").isEqualTo("CUSTOMER");
    }

    @Test
    void spoofedIdentityHeadersAreRemovedOnPublicRoutes() {
        client.post().uri("/api/auth/login")
                .header("X-User-Name", "admin")
                .contentType(MediaType.APPLICATION_JSON).bodyValue("{}")
                .exchange()
                .expectStatus().isOk()
                .expectBody().jsonPath("$.name").isEqualTo("");
    }

    @Test
    void internalEndpointsAreBlockedEvenWithValidToken() {
        client.post().uri("/api/accounts/internal/123/debit")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokens.valid(42, "nikhil", "CUSTOMER"))
                .exchange()
                .expectStatus().isForbidden();
    }

    private static HttpServer startEchoBackend() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            server.createContext("/", exchange -> {
                exchange.getRequestBody().readAllBytes();
                String json = """
                        {"id":"%s","name":"%s","role":"%s"}""".formatted(
                        header(exchange.getRequestHeaders().getFirst("X-User-Id")),
                        header(exchange.getRequestHeaders().getFirst("X-User-Name")),
                        header(exchange.getRequestHeaders().getFirst("X-User-Role")));
                byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            });
            server.start();
            return server;
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String header(String value) {
        return value == null ? "" : value;
    }
}
