package com.nikhil.banking.notification.notification;

import com.jayway.jsonpath.JsonPath;
import org.apache.kafka.clients.consumer.Consumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.awaitility.Awaitility;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpHeaders;
import org.springframework.kafka.config.KafkaListenerEndpointRegistry;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.test.EmbeddedKafkaBroker;
import org.springframework.kafka.test.context.EmbeddedKafka;
import org.springframework.kafka.test.utils.ContainerTestUtils;
import org.springframework.kafka.test.utils.KafkaTestUtils;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.AopTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;

import static com.nikhil.banking.notification.TestTokens.bearer;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sends real records through an embedded Kafka broker and reads the result through the API. */
@SpringBootTest
@AutoConfigureMockMvc
@EmbeddedKafka(partitions = 1)
class NotificationIntegrationTest {

    private static final String TOPIC = "banking.transactions.v1";
    private static final String DLT = "banking.transactions.v1.notification-service.dlt";
    private static final AtomicLong USER_IDS = new AtomicLong(100);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private KafkaTemplate<Object, Object> kafka;
    @Autowired
    private NotificationRepository repository;
    @Autowired
    private EmbeddedKafkaBroker broker;
    @Autowired
    private KafkaListenerEndpointRegistry listeners;
    @MockitoSpyBean
    private NotificationService service;

    // New users for every test, so tests don't see each other's notifications.
    private final long alice = USER_IDS.incrementAndGet();
    private final long bob = USER_IDS.incrementAndGet();

    @BeforeEach
    void waitForConsumer() {
        listeners.getListenerContainers().forEach(c -> ContainerTestUtils.waitForAssignment(c, 3));
    }

    // ---------------------------------------------------------------- consuming

    @Test
    void completedTransferNotifiesBothUsers() throws Exception {
        publish(transfer(newId()));
        awaitNotifications(alice, 1);
        awaitNotifications(bob, 1);

        mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, bearer(bob, "bob")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].type").value("MONEY_IN"))
                .andExpect(jsonPath("$.content[0].message")
                        .value("INR 75.00 was received in account ending 0002 from account ending 0001."))
                .andExpect(jsonPath("$.content[0].read").value(false))
                .andExpect(jsonPath("$.page.totalElements").value(1));
    }

    @Test
    void duplicateDeliveryNotifiesOnlyOnce() {
        String eventId = newId();
        publish(transfer(eventId));
        publish(transfer(eventId));

        verify(target(), timeout(10_000).times(2))
                .notifyUsers(argThat(e -> eventId.equals(e.eventId())));
        awaitNotifications(alice, 1);
        assertThat(count(bob)).isEqualTo(1);
    }

    @Test
    void temporaryFailureIsRetried() {
        String eventId = newId();
        doThrow(new TransientDataAccessResourceException("db down")).doCallRealMethod()
                .when(target()).notifyUsers(argThat(e -> e != null && eventId.equals(e.eventId())));

        publish(transfer(eventId));

        awaitNotifications(alice, 1);
        verify(target(), times(2)).notifyUsers(argThat(e -> eventId.equals(e.eventId())));
    }

    @Test
    void permanentFailureGoesToDeadLetterTopicAfterRetries() {
        String eventId = newId();
        doThrow(new IllegalStateException("bug")).when(target())
                .notifyUsers(argThat(e -> e != null && eventId.equals(e.eventId())));

        publish(transfer(eventId));

        awaitDeadLetter(eventId);
        verify(target(), times(3)).notifyUsers(argThat(e -> eventId.equals(e.eventId()))); // 1 + 2 retries
        assertThat(count(alice)).isZero();
    }

    @Test
    void brokenMessagesAreDeadLetteredWithoutBlockingTheNextOne() {
        String marker = newId();
        publish("not json " + marker);
        String missingFields = newId();
        publish("{\"eventId\":\"" + missingFields + "\"}");
        publish(transfer(newId()));

        awaitNotifications(alice, 1);
        awaitDeadLetter(marker);
        awaitDeadLetter(missingFields);
    }

    // ---------------------------------------------------------------- API

    @Test
    void readingNotifications() throws Exception {
        publish(transfer(newId()));
        publish(transfer(newId()));
        awaitNotifications(alice, 2);
        String token = bearer(alice, "alice");

        String body = mockMvc.perform(get("/api/notifications").header(HttpHeaders.AUTHORIZATION, token))
                .andReturn().getResponse().getContentAsString();
        String reference = JsonPath.read(body, "$.content[0].reference");

        mockMvc.perform(patch("/api/notifications/" + reference + "/read").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.read").value(true));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.unread").value(1));
        mockMvc.perform(get("/api/notifications").param("unreadOnly", "true").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.content.length()").value(1));
        mockMvc.perform(post("/api/notifications/read-all").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.updated").value(1));
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, token))
                .andExpect(jsonPath("$.unread").value(0));
        // Bob's copies are untouched.
        mockMvc.perform(get("/api/notifications/unread-count").header(HttpHeaders.AUTHORIZATION, bearer(bob, "bob")))
                .andExpect(jsonPath("$.unread").value(2));
    }

    @Test
    void cannotTouchSomeoneElsesNotification() throws Exception {
        publish(transfer(newId()));
        awaitNotifications(alice, 1);
        String reference = forUser(alice).getFirst().getReference();

        mockMvc.perform(patch("/api/notifications/" + reference + "/read")
                        .header(HttpHeaders.AUTHORIZATION, bearer(bob, "bob")))
                .andExpect(status().isNotFound());
        assertThat(forUser(alice).getFirst().getReadAt()).isNull();
    }

    @Test
    void tokenIsRequiredAndMustMatchTheGatewayHeader() throws Exception {
        mockMvc.perform(get("/api/notifications")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications").header("X-User-Id", alice)).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/notifications").header("X-User-Id", bob)
                .header(HttpHeaders.AUTHORIZATION, bearer(alice, "alice"))).andExpect(status().isUnauthorized());
    }

    // ---------------------------------------------------------------- helpers

    private static String newId() {
        return UUID.randomUUID().toString();
    }

    /** Exactly the JSON transaction-service writes, plus a field this service doesn't know. */
    private String transfer(String eventId) {
        return """
                {"eventId":"%s","transactionReference":"%s","type":"TRANSFER","status":"COMPLETED",
                 "fromAccountNumber":"100000000001","toAccountNumber":"100000000002","amount":75.00,"currency":"INR",
                 "initiatedBy":%d,"toOwnerId":%d,"failureReason":null,"occurredAt":"2026-01-15T10:15:30.123456Z",
                 "addedLater":"ignored"}""".formatted(eventId, newId(), alice, bob);
    }

    private void publish(String json) {
        kafka.send(TOPIC, "key", json).join();
    }

    private NotificationService target() {
        return AopTestUtils.getUltimateTargetObject(service);
    }

    private List<Notification> forUser(long userId) {
        return repository.findByUserIdOrderByOccurredAtDescIdDesc(userId, Pageable.ofSize(50)).getContent();
    }

    private int count(long userId) {
        return forUser(userId).size();
    }

    private void awaitNotifications(long userId, int expected) {
        Awaitility.await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(count(userId)).isEqualTo(expected));
    }

    private void awaitDeadLetter(String text) {
        var config = KafkaTestUtils.consumerProps("dlt-" + UUID.randomUUID(), "false", broker);
        config.put("auto.offset.reset", "earliest");
        try (Consumer<String, String> consumer = new DefaultKafkaConsumerFactory<>(
                config, new StringDeserializer(), new StringDeserializer()).createConsumer()) {
            consumer.subscribe(List.of(DLT));
            Awaitility.await().atMost(Duration.ofSeconds(10)).until(() -> {
                for (var record : consumer.poll(Duration.ofMillis(200)).records(DLT)) {
                    if (record.value().contains(text)) {
                        return true;
                    }
                }
                return false;
            });
        }
    }
}
