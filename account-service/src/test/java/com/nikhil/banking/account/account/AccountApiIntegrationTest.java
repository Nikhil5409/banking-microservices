package com.nikhil.banking.account.account;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.nikhil.banking.account.ledger.LedgerEntryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import static com.nikhil.banking.account.TestSupport.INTERNAL_API_KEY;
import static com.nikhil.banking.account.TestSupport.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AccountApiIntegrationTest {

    private static final String ALICE = bearer(1, "alice");
    private static final String BOB = bearer(2, "bob");

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ObjectMapper objectMapper;
    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;

    @BeforeEach
    void cleanDatabase() {
        ledgerEntryRepository.deleteAll();
        accountRepository.deleteAll();
    }

    @Test
    void openAccountUsesOwnerFromTokenAndStartsAtZero() throws Exception {
        open(ALICE, "SAVINGS")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.accountNumber").isString())
                .andExpect(jsonPath("$.type").value("SAVINGS"))
                .andExpect(jsonPath("$.balance").value(0))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.ownerId").doesNotExist());

        Account saved = accountRepository.findAll().getFirst();
        assertThat(saved.getOwnerId()).isEqualTo(1L);
        assertThat(saved.getOwnerUsername()).isEqualTo("alice");
    }

    @Test
    void requestsWithoutValidTokenAreRejected() throws Exception {
        mockMvc.perform(get("/api/accounts")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/accounts").header(HttpHeaders.AUTHORIZATION, "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void forgedGatewayHeaderThatDisagreesWithTokenIsRejected() throws Exception {
        mockMvc.perform(get("/api/accounts")
                        .header(HttpHeaders.AUTHORIZATION, ALICE)
                        .header("X-User-Id", "2"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void forgedGatewayHeadersWithoutTokenGetNothing() throws Exception {
        mockMvc.perform(get("/api/accounts")
                        .header("X-User-Id", "1")
                        .header("X-User-Name", "alice")
                        .header("X-User-Role", "CUSTOMER"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void usersOnlySeeTheirOwnAccounts() throws Exception {
        open(ALICE, "SAVINGS");
        open(ALICE, "CURRENT");
        open(BOB, "SAVINGS");

        mockMvc.perform(get("/api/accounts").header(HttpHeaders.AUTHORIZATION, ALICE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
        mockMvc.perform(get("/api/accounts").header(HttpHeaders.AUTHORIZATION, BOB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void anotherUsersAccountLooksLikeItDoesNotExist() throws Exception {
        String aliceAccount = accountNumberOf(open(ALICE, "SAVINGS"));

        mockMvc.perform(get("/api/accounts/" + aliceAccount).header(HttpHeaders.AUTHORIZATION, BOB))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/accounts/" + aliceAccount + "/freeze").header(HttpHeaders.AUTHORIZATION, BOB))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/accounts/" + aliceAccount).header(HttpHeaders.AUTHORIZATION, ALICE))
                .andExpect(status().isOk());
    }

    @Test
    void accountLimitIsEnforced() throws Exception {
        for (int i = 0; i < 3; i++) {
            open(ALICE, "SAVINGS").andExpect(status().isCreated());
        }
        open(ALICE, "SAVINGS")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.title").value("Account limit reached"));
    }

    @Test
    void freezeAndUnfreeze() throws Exception {
        String number = accountNumberOf(open(ALICE, "SAVINGS"));

        mockMvc.perform(post("/api/accounts/" + number + "/freeze").header(HttpHeaders.AUTHORIZATION, ALICE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FROZEN"));
        mockMvc.perform(post("/api/accounts/" + number + "/freeze").header(HttpHeaders.AUTHORIZATION, ALICE))
                .andExpect(status().isConflict());
        mockMvc.perform(post("/api/accounts/" + number + "/unfreeze").header(HttpHeaders.AUTHORIZATION, ALICE))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    @Test
    void unknownAccountTypeIsRejected() throws Exception {
        open(ALICE, "GOLD").andExpect(status().isBadRequest());
    }

    @Test
    void userTokenCannotReachInternalEndpoints() throws Exception {
        String number = accountNumberOf(open(ALICE, "SAVINGS"));

        mockMvc.perform(post("/api/accounts/internal/" + number + "/credit")
                        .header(HttpHeaders.AUTHORIZATION, ALICE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1000000,\"reference\":\"FREE-MONEY\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void internalApiKeyCannotReachUserEndpoints() throws Exception {
        mockMvc.perform(get("/api/accounts").header("X-Internal-Api-Key", INTERNAL_API_KEY))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions open(String token, String type) throws Exception {
        return mockMvc.perform(post("/api/accounts")
                .header(HttpHeaders.AUTHORIZATION, token)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"type\":\"" + type + "\"}"));
    }

    private String accountNumberOf(ResultActions result) throws Exception {
        String body = result.andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body).get("accountNumber").asText();
    }
}
