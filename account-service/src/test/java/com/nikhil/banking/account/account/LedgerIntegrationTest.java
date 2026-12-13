package com.nikhil.banking.account.account;

import com.nikhil.banking.account.ledger.BalanceUpdateRequest;
import com.nikhil.banking.account.ledger.LedgerEntryRepository;
import com.nikhil.banking.account.ledger.LedgerService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static com.nikhil.banking.account.TestSupport.INTERNAL_API_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class LedgerIntegrationTest {

    private static final String NUMBER = "100000000001";

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AccountRepository accountRepository;
    @Autowired
    private LedgerEntryRepository ledgerEntryRepository;
    @Autowired
    private LedgerService ledgerService;

    @BeforeEach
    void setUp() {
        ledgerEntryRepository.deleteAll();
        accountRepository.deleteAll();
        accountRepository.save(new Account(NUMBER, 1L, "alice", AccountType.SAVINGS, "INR"));
    }

    @Test
    void creditAndDebitUpdateBalanceAndWriteLedger() throws Exception {
        change("credit", "100.00", "REF-1").andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceAfter").value(100.00))
                .andExpect(jsonPath("$.replayed").value(false));
        change("debit", "40.25", "REF-2").andExpect(status().isOk())
                .andExpect(jsonPath("$.balanceAfter").value(59.75));

        assertThat(balance()).isEqualByComparingTo("59.75");
        assertThat(ledgerEntryRepository.count()).isEqualTo(2);
    }

    @Test
    void sameReferenceIsAppliedOnlyOnce() throws Exception {
        change("credit", "100.00", "REF-1").andExpect(status().isOk());
        change("credit", "100.00", "REF-1").andExpect(status().isOk())
                .andExpect(jsonPath("$.replayed").value(true))
                .andExpect(jsonPath("$.balanceAfter").value(100.00));

        assertThat(balance()).isEqualByComparingTo("100.00");
        assertThat(ledgerEntryRepository.count()).isEqualTo(1);
    }

    @Test
    void reusingAReferenceForADifferentChangeIsRejected() throws Exception {
        change("credit", "100.00", "REF-1").andExpect(status().isOk());
        change("credit", "999.00", "REF-1").andExpect(status().isConflict());
        change("debit", "100.00", "REF-1").andExpect(status().isConflict());

        assertThat(balance()).isEqualByComparingTo("100.00");
    }

    @Test
    void overdraftIsRejectedAndNothingIsRecorded() throws Exception {
        change("credit", "10.00", "REF-1");
        change("debit", "10.01", "REF-2")
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.title").value("Insufficient funds"));

        assertThat(balance()).isEqualByComparingTo("10.00");
        assertThat(ledgerEntryRepository.count()).isEqualTo(1);
    }

    @Test
    void invalidAmountsAreRejected() throws Exception {
        change("credit", "0", "REF-1").andExpect(status().isBadRequest());
        change("credit", "-5", "REF-2").andExpect(status().isBadRequest());
        change("credit", "1.001", "REF-3").andExpect(status().isBadRequest());
    }

    @Test
    void wrongOrMissingApiKeyIsRejected() throws Exception {
        mockMvc.perform(post("/api/accounts/internal/" + NUMBER + "/credit")
                        .header("X-Internal-Api-Key", "wrong-key-wrong-key-wrong-key-wrong")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"amount\":1,\"reference\":\"REF-1\"}"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/accounts/internal/" + NUMBER))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void describeReturnsOwnerAndStatus() throws Exception {
        mockMvc.perform(get("/api/accounts/internal/" + NUMBER).header("X-Internal-Api-Key", INTERNAL_API_KEY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ownerId").value(1))
                .andExpect(jsonPath("$.status").value("ACTIVE"));
    }

    /**
     * 20 threads try to debit 10 each from an account holding 100, all at the same moment.
     * Whatever the interleaving, money must never be lost or created:
     * the final balance must equal 100 minus 10 for every debit that was recorded,
     * and at most 10 debits can succeed.
     */
    @Test
    void concurrentDebitsNeverLoseOrCreateMoney() throws Exception {
        ledgerService.credit(NUMBER, new BalanceUpdateRequest(new BigDecimal("100.00"), "SEED"));

        int threads = 20;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> results = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            String reference = "DEBIT-" + i;
            results.add(pool.submit(() -> {
                start.await();
                try {
                    ledgerService.debit(NUMBER, new BalanceUpdateRequest(new BigDecimal("10.00"), reference));
                    return true;
                } catch (RuntimeException rejected) {
                    return false;
                }
            }));
        }
        start.countDown();
        int succeeded = 0;
        for (Future<Boolean> result : results) {
            if (result.get(30, TimeUnit.SECONDS)) {
                succeeded++;
            }
        }
        pool.shutdown();

        long debitsRecorded = ledgerEntryRepository.count() - 1; // minus the seed credit
        assertThat(debitsRecorded).isEqualTo(succeeded);
        assertThat(succeeded).isBetween(1, 10);
        assertThat(balance()).isEqualByComparingTo(
                new BigDecimal("100.00").subtract(new BigDecimal("10.00").multiply(BigDecimal.valueOf(succeeded))));
    }

    private ResultActions change(String type, String amount, String reference) throws Exception {
        return mockMvc.perform(post("/api/accounts/internal/" + NUMBER + "/" + type)
                .header("X-Internal-Api-Key", INTERNAL_API_KEY)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"amount\":" + amount + ",\"reference\":\"" + reference + "\"}"));
    }

    private BigDecimal balance() {
        return accountRepository.findByAccountNumber(NUMBER).orElseThrow().getBalance();
    }
}
