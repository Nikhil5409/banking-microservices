package com.nikhil.banking.gateway.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.net.ServerSocket;

/** Routes to a port where nothing is listening, like a service that has just stopped. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ServiceUnavailableIntegrationTest {

    @Autowired
    private WebTestClient client;

    @DynamicPropertySource
    static void routeToStoppedService(DynamicPropertyRegistry registry) throws IOException {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0)) {
            closedPort = socket.getLocalPort();
        }
        String prefix = "spring.cloud.gateway.server.webflux.routes[0].";
        registry.add(prefix + "id", () -> "stopped");
        registry.add(prefix + "uri", () -> "http://localhost:" + closedPort);
        registry.add(prefix + "predicates[0]", () -> "Path=/api/**");
    }

    @Test
    void unreachableServiceReturns503() {
        client.get().uri("/api/accounts")
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + TestTokens.valid(42, "nikhil", "CUSTOMER"))
                .exchange()
                .expectStatus().isEqualTo(503)
                .expectHeader().contentType(MediaType.APPLICATION_PROBLEM_JSON)
                .expectHeader().valueEquals(HttpHeaders.RETRY_AFTER, "10")
                .expectBody().jsonPath("$.status").isEqualTo(503);
    }
}
