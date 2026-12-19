package com.nikhil.banking.transaction.transaction;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.github.tomakehurst.wiremock.client.WireMock;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.exactly;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.matching;
import static com.github.tomakehurst.wiremock.client.WireMock.matchingJsonPath;
import static com.github.tomakehurst.wiremock.client.WireMock.okJson;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.nikhil.banking.transaction.TestTokens.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Runs the real service (security, Feign, Resilience4j, saga, H2) with
 * account-service replaced by WireMock, so we can make it say "no", fail,
 * or disappear at exactly the step we want.
 */
@SpringBootTest
@AutoConfigureMockMvc
class TransactionFlowIntegrationTest {

    @RegisterExtension
    static WireMockExtension accountService = WireMockExtension.newInstance()
            .options(wireMockConfig().dynamicPort())
            .build();

    private static final String INTERNAL = "/api/accounts/internal/";
    private static final String API_KEY = "test-internal-key-0123456789abcdef0123";

    private static final String ALICE = bearer(1, "alice");
    private static final String ALICE_ACC = "100000000001";
    private static final String BOB_ACC = "100000000002";

    @DynamicPropertySource
    static void pointFeignAtWireMock(DynamicPropertyRegistry registry) {
        registry.add("spring.cloud.openfeign.client.config.account-service.url", accountService::baseUrl);
    }

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private TransactionRepository repository;
    @Autowired
    private TransactionProcessor processor;
    @Autowired
    private TransactionProperties properties;
    @Autowired
    private CircuitBreakerRegistry circuitBreakers;

    @BeforeEach
    void reset() {
        repository.deleteAll();
        circuitBreakers.circuitBreaker("accountService").reset();
        accountService.resetAll();
        account(ALICE_ACC, 1);
        account(BOB_ACC, 2);
    }

    // ---------------------------------------------------------------- happy paths

    @Test
    void transferDebitsSenderThenCreditsReceiver() throws Exception {
        accepts(ALICE_ACC, "debit");
        accepts(BOB_ACC, "credit");

        transfer("key-1", "250.00")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.type").value("TRANSFER"))
                .andExpect(jsonPath("$.reference").isString());

        accountService.verify(exactly(1), postRequestedFor(urlEqualTo(INTERNAL + ALICE_ACC + "/debit"))
                .withHeader("X-Internal-Api-Key", equalTo(API_KEY))
                .withRequestBody(matchingJsonPath("$.reference", matching("TX-\\d+-DEBIT")))
                .withRequestBody(matchingJsonPath("$.amount", equalTo("250.0"))));
        accountService.verify(exactly(1), postRequestedFor(urlEqualTo(INTERNAL + BOB_ACC + "/credit"))
                .withRequestBody(matchingJsonPath("$.reference", matching("TX-\\d+-CREDIT"))));
    }

    @Test
    void depositAndWithdrawalComplete() throws Exception {
        accepts(ALICE_ACC, "credit");
        accepts(ALICE_ACC, "debit");

        send("/deposits", ALICE, "dep-1", "{\"accountNumber\":\"" + ALICE_ACC + "\",\"amount\":100}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        send("/withdrawals", ALICE, "wd-1", "{\"accountNumber\":\"" + ALICE_ACC + "\",\"amount\":40}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    // ---------------------------------------------------------------- business failures

    @Test
    void insufficientFundsFailsWithoutRetryingOrCrediting() throws Exception {
        rejects(ALICE_ACC, "debit", 422, "Insufficient funds in account " + ALICE_ACC);

        transfer("key-1", "250.00")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Transaction failed"))
                .andExpect(jsonPath("$.transaction.status").value("FAILED"))
                .andExpect(jsonPath("$.detail").value("Insufficient funds in account " + ALICE_ACC));

        // A definite "no" is never retried, and no money was sent anywhere.
        accountService.verify(exactly(1), postRequestedFor(urlEqualTo(INTERNAL + ALICE_ACC + "/debit")));
        accountService.verify(exactly(0), postRequestedFor(urlEqualTo(INTERNAL + BOB_ACC + "/credit")));
    }

    @Test
    void rejectedCreditRefundsTheSender() throws Exception {
        accepts(ALICE_ACC, "debit");
        rejects(BOB_ACC, "credit", 409, "Account " + BOB_ACC + " is FROZEN");
        accepts(ALICE_ACC, "credit"); // the refund

        transfer("key-1", "250.00")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Transaction reversed"))
                .andExpect(jsonPath("$.transaction.status").value("COMPENSATED"))
                .andExpect(jsonPath("$.transaction.failureReason").value("Account " + BOB_ACC + " is FROZEN"));

        accountService.verify(exactly(1), postRequestedFor(urlEqualTo(INTERNAL + ALICE_ACC + "/credit"))
                .withRequestBody(matchingJsonPath("$.reference", matching("TX-\\d+-REFUND")))
                .withRequestBody(matchingJsonPath("$.amount", equalTo("250.0"))));
    }

    // ---------------------------------------------------------------- outages and recovery

    @Test
    void creditOutageIsRetriedThenFinishedByRecovery() throws Exception {
        accepts(ALICE_ACC, "debit");
        accountService.stubFor(WireMock.post(urlEqualTo(INTERNAL + BOB_ACC + "/credit"))
                .willReturn(aResponse().withStatus(503)));

        String reference = referenceOf(transfer("key-1", "250.00")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("DEBITED")));

        // The credit was tried 3 times (Resilience4j retry) before pausing.
        accountService.verify(exactly(3), postRequestedFor(urlEqualTo(INTERNAL + BOB_ACC + "/credit")));

        // 3 failures out of 6 calls: the circuit opened, so callers now fail fast.
        CircuitBreaker breaker = circuitBreakers.circuitBreaker("accountService");
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);

        // account-service comes back and the open period passes (simulated here)...
        accepts(BOB_ACC, "credit");
        breaker.transitionToHalfOpenState();

        // ...so the recovery job's trial call succeeds and finishes the transfer.
        recoveryJob().recoverStuckTransactions();

        assertThat(repository.findByReference(reference).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.COMPLETED);
        // The sender was debited exactly once in total, never again by recovery.
        accountService.verify(exactly(1), postRequestedFor(urlEqualTo(INTERNAL + ALICE_ACC + "/debit")));
    }

    @Test
    void transactionLeftPendingByACrashIsResumed() {
        accepts(ALICE_ACC, "debit");
        accepts(BOB_ACC, "credit");
        Transaction crashed = repository.save(new Transaction(TransactionType.TRANSFER, ALICE_ACC, BOB_ACC, 2L,
                new BigDecimal("75.00"), "INR", 1L, "crashed-key", "hash"));

        recoveryJob().recoverStuckTransactions();

        assertThat(repository.findById(crashed.getId()).orElseThrow().getStatus())
                .isEqualTo(TransactionStatus.COMPLETED);
    }

    @Test
    void timeoutCountsAsNoAnswer() throws Exception {
        accountService.stubFor(WireMock.post(urlEqualTo(INTERNAL + ALICE_ACC + "/debit"))
                .willReturn(okJson("{}").withFixedDelay(2000))); // longer than the 1s read timeout

        transfer("key-1", "250.00")
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void circuitOpensWhenAccountServiceKeepsFailing() throws Exception {
        accountService.stubFor(WireMock.get(urlEqualTo(INTERNAL + ALICE_ACC)).willReturn(aResponse().withStatus(500)));

        for (int i = 0; i < 4; i++) {
            transfer("key-" + i, "10.00")
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(header().string(HttpHeaders.RETRY_AFTER, "10"));
        }

        // 4 requests x 3 attempts would be 12 calls, but the circuit opened after 5
        // failures and every later call failed fast without reaching account-service.
        accountService.verify(exactly(5), getRequestedFor(urlEqualTo(INTERNAL + ALICE_ACC)));
        assertThat(circuitBreakers.circuitBreaker("accountService").getState())
                .isEqualTo(CircuitBreaker.State.OPEN);
    }

    // ---------------------------------------------------------------- idempotency

    @Test
    void sameIdempotencyKeyReturnsOriginalWithoutMovingMoneyAgain() throws Exception {
        accepts(ALICE_ACC, "debit");
        accepts(BOB_ACC, "credit");

        String first = referenceOf(transfer("key-1", "250.00").andExpect(status().isCreated()));
        String second = referenceOf(transfer("key-1", "250.00").andExpect(status().isCreated()));

        assertThat(second).isEqualTo(first);
        assertThat(repository.count()).isEqualTo(1);
        accountService.verify(exactly(1), postRequestedFor(urlEqualTo(INTERNAL + ALICE_ACC + "/debit")));
    }

    @Test
    void sameIdempotencyKeyWithDifferentBodyIsRejected() throws Exception {
        accepts(ALICE_ACC, "debit");
        accepts(BOB_ACC, "credit");

        transfer("key-1", "250.00").andExpect(status().isCreated());
        transfer("key-1", "999.00").andExpect(status().isConflict());
    }

    @Test
    void idempotencyKeyIsRequired() throws Exception {
        mockMvc.perform(post("/api/transactions/transfers")
                        .header(HttpHeaders.AUTHORIZATION, ALICE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferJson("250.00")))
                .andExpect(status().isBadRequest());
    }

    // ---------------------------------------------------------------- ownership and validation

    @Test
    void cannotMoveMoneyOutOfSomeoneElsesAccount() throws Exception {
        send("/transfers", bearer(2, "bob"), "key-1", transferJson("250.00"))
                .andExpect(status().isNotFound());
        send("/withdrawals", bearer(2, "bob"), "key-2", "{\"accountNumber\":\"" + ALICE_ACC + "\",\"amount\":1}")
                .andExpect(status().isNotFound());

        accountService.verify(exactly(0), postRequestedFor(urlEqualTo(INTERNAL + ALICE_ACC + "/debit")));
    }

    @Test
    void transferToUnknownAccountIs404() throws Exception {
        rejectsDescribe("999999999999");

        send("/transfers", ALICE, "key-1",
                "{\"fromAccountNumber\":\"" + ALICE_ACC + "\",\"toAccountNumber\":\"999999999999\",\"amount\":1}")
                .andExpect(status().isNotFound());
    }

    @Test
    void invalidTransfersAreRejectedBeforeAnyMoneyMoves() throws Exception {
        send("/transfers", ALICE, "k1",
                "{\"fromAccountNumber\":\"" + ALICE_ACC + "\",\"toAccountNumber\":\"" + ALICE_ACC + "\",\"amount\":1}")
                .andExpect(status().isUnprocessableEntity());
        send("/transfers", ALICE, "k2", transferJson("0"))
                .andExpect(status().isBadRequest());
        send("/transfers", ALICE, "k3", transferJson("1000000.01"))
                .andExpect(status().isUnprocessableEntity());
        send("/transfers", ALICE, "k4",
                "{\"fromAccountNumber\":\"123\",\"toAccountNumber\":\"" + BOB_ACC + "\",\"amount\":1}")
                .andExpect(status().isBadRequest());

        assertThat(repository.count()).isZero();
    }

    @Test
    void requestsWithoutTokenAreRejected() throws Exception {
        mockMvc.perform(post("/api/transactions/transfers")
                        .header("Idempotency-Key", "k")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(transferJson("1")))
                .andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- reads

    @Test
    void historyShowsTransfersSentAndReceived() throws Exception {
        accepts(ALICE_ACC, "debit");
        accepts(BOB_ACC, "credit");
        accepts(ALICE_ACC, "credit");
        transfer("key-1", "250.00");
        send("/deposits", ALICE, "dep-1", "{\"accountNumber\":\"" + ALICE_ACC + "\",\"amount\":100}");

        mockMvc.perform(get("/api/transactions").param("accountNumber", ALICE_ACC)
                        .header(HttpHeaders.AUTHORIZATION, ALICE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(2))
                .andExpect(jsonPath("$.content[0].type").value("DEPOSIT"))
                .andExpect(jsonPath("$.page.totalElements").value(2));

        // Bob sees the incoming transfer in his own account's history.
        mockMvc.perform(get("/api/transactions").param("accountNumber", BOB_ACC)
                        .header(HttpHeaders.AUTHORIZATION, bearer(2, "bob")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1));

        // ...but can't read Alice's.
        mockMvc.perform(get("/api/transactions").param("accountNumber", ALICE_ACC)
                        .header(HttpHeaders.AUTHORIZATION, bearer(2, "bob")))
                .andExpect(status().isNotFound());
    }

    @Test
    void onlyTheInitiatorCanReadATransactionByReference() throws Exception {
        accepts(ALICE_ACC, "debit");
        accepts(BOB_ACC, "credit");
        String reference = referenceOf(transfer("key-1", "250.00"));

        mockMvc.perform(get("/api/transactions/" + reference).header(HttpHeaders.AUTHORIZATION, ALICE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"));
        mockMvc.perform(get("/api/transactions/" + reference).header(HttpHeaders.AUTHORIZATION, bearer(3, "eve")))
                .andExpect(status().isNotFound());
    }

    // ---------------------------------------------------------------- helpers

    private TransactionRecoveryJob recoveryJob() {
        return new TransactionRecoveryJob(repository, processor, properties);
    }

    private ResultActions transfer(String key, String amount) throws Exception {
        return send("/transfers", ALICE, key, transferJson(amount));
    }

    private static String transferJson(String amount) {
        return "{\"fromAccountNumber\":\"" + ALICE_ACC + "\",\"toAccountNumber\":\"" + BOB_ACC
                + "\",\"amount\":" + amount + "}";
    }

    private ResultActions send(String path, String token, String key, String json) throws Exception {
        return mockMvc.perform(post("/api/transactions" + path)
                .header(HttpHeaders.AUTHORIZATION, token)
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json));
    }

    private String referenceOf(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString()).get("reference").asText();
    }

    private static void account(String number, long ownerId) {
        accountService.stubFor(WireMock.get(urlEqualTo(INTERNAL + number)).willReturn(okJson("""
                {"accountNumber":"%s","ownerId":%d,"status":"ACTIVE","currency":"INR"}""".formatted(number, ownerId))));
    }

    private static void rejectsDescribe(String number) {
        accountService.stubFor(WireMock.get(urlEqualTo(INTERNAL + number)).willReturn(aResponse()
                .withStatus(404)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"detail\":\"Account not found: " + number + "\"}")));
    }

    private static void accepts(String number, String operation) {
        accountService.stubFor(WireMock.post(urlEqualTo(INTERNAL + number + "/" + operation)).willReturn(okJson("""
                {"accountNumber":"%s","reference":"ref","type":"%s","amount":1,"balanceAfter":1,"replayed":false}"""
                .formatted(number, operation.toUpperCase()))));
    }

    private static void rejects(String number, String operation, int status, String detail) {
        accountService.stubFor(WireMock.post(urlEqualTo(INTERNAL + number + "/" + operation)).willReturn(aResponse()
                .withStatus(status)
                .withHeader("Content-Type", "application/problem+json")
                .withBody("{\"detail\":\"" + detail + "\"}")));
    }

}
