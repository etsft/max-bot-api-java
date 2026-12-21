/*
 * Copyright 2026 Boris Tarelkin
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package ru.max.botapi.longpolling;

import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.max.botapi.client.JdkHttpMaxTransportClient;
import ru.max.botapi.client.MaxBotAPI;
import ru.max.botapi.client.MaxClient;
import ru.max.botapi.client.MaxClientConfig;
import ru.max.botapi.core.MaxSerializer;
import ru.max.botapi.model.BotAddedUpdate;
import ru.max.botapi.model.BotRemovedUpdate;
import ru.max.botapi.model.BotStartedUpdate;
import ru.max.botapi.model.UnknownUpdate;
import ru.max.botapi.model.Update;
import ru.max.botapi.model.UpdateType;
import ru.max.botapi.testsupport.TestSerializers;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.moreThanOrExactly;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link MaxLongPollingConsumer} using WireMock.
 */
@WireMockTest
class MaxLongPollingConsumerTest {

    private static final String TOKEN = "test-token";
    private static final String CONTENT_JSON = "application/json";

    private MaxBotAPI api;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wmInfo) {
        MaxClientConfig config = MaxClientConfig.builder()
                .baseUrl(wmInfo.getHttpBaseUrl())
                .enableRateLimiting(false)
                .maxRetries(0)
                .build();
        MaxSerializer serializer = TestSerializers.create();
        JdkHttpMaxTransportClient transport = new JdkHttpMaxTransportClient(TOKEN, config);
        MaxClient client = new MaxClient(transport, serializer, config);
        api = new MaxBotAPI(client);
    }

    @Test
    void backoffDoublesUpToThirtySeconds() {
        assertThat(MaxLongPollingConsumer.backoffMillis(1)).isEqualTo(1_000L);
        assertThat(MaxLongPollingConsumer.backoffMillis(2)).isEqualTo(2_000L);
        assertThat(MaxLongPollingConsumer.backoffMillis(5)).isEqualTo(16_000L);
        assertThat(MaxLongPollingConsumer.backoffMillis(6)).isEqualTo(30_000L);
        assertThat(MaxLongPollingConsumer.backoffMillis(1_000)).isEqualTo(30_000L);
    }

    @Test
    void pollsUpdatesAndDispatchesToHandler() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        List<Update> received = new CopyOnWriteArrayList<>();

        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("""
                                {
                                  "updates": [
                                    {
                                      "update_type": "message_created",
                                      "timestamp": 1700001000000,
                                      "message": {
                                        "sender": {
                                          "user_id": 99001,
                                          "name": "John Doe",
                                          "is_bot": false,
                                          "last_activity_time": 1700000100000
                                        },
                                        "recipient": {"chat_id": 50001, "chat_type": "chat"},
                                        "timestamp": 1700001000000,
                                        "body": {"mid": "msg_lp_001", "seq": 1, "text": "Hello!"}
                                      }
                                    }
                                  ],
                                  "marker": null
                                }
                                """)));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .handler(update -> {
                    received.add(update);
                    latch.countDown();
                })
                .build();

        consumer.start();

        boolean received1 = latch.await(5, TimeUnit.SECONDS);
        consumer.stop();

        assertThat(received1).isTrue();
        assertThat(received).isNotEmpty();
    }

    @Test
    void advancesMarkerBetweenPolls() throws Exception {
        CountDownLatch secondPollLatch = new CountDownLatch(1);
        AtomicInteger callCount = new AtomicInteger(0);

        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("""
                                {
                                  "updates": [
                                    {
                                      "update_type": "bot_started",
                                      "timestamp": 1700001000000,
                                      "chat_id": 60001,
                                      "user": {
                                        "user_id": 99001,
                                        "name": "Alice",
                                        "is_bot": false,
                                        "last_activity_time": 1700000100000
                                      }
                                    }
                                  ],
                                  "marker": 9999
                                }
                                """)));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .handler(update -> {
                    if (callCount.incrementAndGet() >= 2) {
                        secondPollLatch.countDown();
                    }
                })
                .build();

        consumer.start();

        boolean secondPollReceived = secondPollLatch.await(10, TimeUnit.SECONDS);
        consumer.stop();

        assertThat(secondPollReceived).isTrue();
        assertThat(consumer.getMarker()).isEqualTo(9999L);

        verify(moreThanOrExactly(2), getRequestedFor(urlPathEqualTo("/updates")));
    }

    @Test
    void malformedUpdateInBatchStillAdvancesMarker() throws Exception {
        CountDownLatch secondPollLatch = new CountDownLatch(1);
        List<Update> received = new CopyOnWriteArrayList<>();

        // The first update lacks the required "message" field; it must not abort the batch
        // nor stall the marker, otherwise the server replays the same batch forever.
        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("""
                                {
                                  "updates": [
                                    {
                                      "update_type": "message_created",
                                      "timestamp": 1700002000000,
                                      "user_locale": "ru"
                                    },
                                    {"update_type":"bot_added","timestamp":1,"chat_id":6,"is_channel":true},
                                    {"update_type":"bot_removed","timestamp":2,"chat_id":6,"is_channel":true},
                                    {
                                      "update_type": "bot_started",
                                      "timestamp": 1700001000000,
                                      "chat_id": 60001,
                                      "user": {
                                        "user_id": 99001,
                                        "name": "Alice",
                                        "is_bot": false,
                                        "last_activity_time": 1700000100000
                                      }
                                    }
                                  ],
                                  "marker": 4242
                                }
                                """)));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .handler(update -> {
                    received.add(update);
                    if (received.size() >= 8) {
                        secondPollLatch.countDown();
                    }
                })
                .build();

        consumer.start();
        boolean secondPollReceived = secondPollLatch.await(10, TimeUnit.SECONDS);
        consumer.stop();

        assertThat(secondPollReceived).isTrue();
        assertThat(consumer.getMarker()).isEqualTo(4242L);
        assertThat(received.get(0)).isInstanceOf(UnknownUpdate.class);
        assertThat(received.get(0).updateType()).isEqualTo("message_created");
        assertThat(received.get(1)).isEqualTo(new BotAddedUpdate(1L, 6L, null, true));
        assertThat(received.get(2)).isEqualTo(new BotRemovedUpdate(2L, 6L, null, true));
        assertThat(received.get(3)).isInstanceOf(BotStartedUpdate.class);
        // The latch fires while the second poll's batch is handled, and the second poll is the
        // first one that carries the marker. Only that one request is guaranteed to have been
        // made by now: a third may or may not reach the server before stop() takes effect.
        verify(moreThanOrExactly(1), getRequestedFor(urlPathEqualTo("/updates"))
                .withQueryParam("marker", containing("4242")));
    }

    @Test
    void stopsGracefully() throws Exception {
        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("""
                                {
                                  "updates": [],
                                  "marker": null
                                }
                                """)));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .handler(update -> {
                })
                .build();

        consumer.start();
        assertThat(consumer.isRunning()).isTrue();

        Thread.sleep(200);
        consumer.stop();
        assertThat(consumer.isRunning()).isFalse();
    }

    @Test
    void recoversFromErrorWithBackoff() throws Exception {
        CountDownLatch errorLatch = new CountDownLatch(1);
        List<Exception> errors = new CopyOnWriteArrayList<>();

        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withStatus(500)
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("{\"code\": \"server_error\", \"message\": \"Internal error\"}")));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .handler(update -> { })
                .onError(e -> {
                    errors.add(e);
                    errorLatch.countDown();
                })
                .build();

        consumer.start();

        boolean errorOccurred = errorLatch.await(5, TimeUnit.SECONDS);
        consumer.stop();

        assertThat(errorOccurred).isTrue();
        assertThat(errors).isNotEmpty();
    }

    @Test
    void filtersUpdateTypes() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);

        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("""
                                {
                                  "updates": [
                                    {
                                      "update_type": "message_created",
                                      "timestamp": 1700001000000,
                                      "message": {
                                        "sender": {
                                          "user_id": 99001,
                                          "name": "John Doe",
                                          "is_bot": false,
                                          "last_activity_time": 1700000100000
                                        },
                                        "recipient": {"chat_id": 50001, "chat_type": "chat"},
                                        "timestamp": 1700001000000,
                                        "body": {"mid": "msg_flt_001", "seq": 1, "text": "Hi!"}
                                      }
                                    }
                                  ],
                                  "marker": null
                                }
                                """)));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .types(Set.of(UpdateType.MESSAGE_CREATED))
                .handler(update -> latch.countDown())
                .build();

        consumer.start();
        boolean done = latch.await(5, TimeUnit.SECONDS);
        consumer.stop();

        assertThat(done).isTrue();
        verify(getRequestedFor(urlPathEqualTo("/updates"))
                .withQueryParam("types", containing("message_created")));
    }

    @Test
    void doubleStartThrowsIllegalStateException() throws Exception {
        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("""
                                {
                                  "updates": [],
                                  "marker": null
                                }
                                """)));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .handler(update -> { })
                .build();

        consumer.start();
        try {
            assertThatThrownBy(consumer::start)
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("already running");
        } finally {
            consumer.stop();
        }
    }

    @Test
    void handlerExceptionDoesNotStopPolling() throws Exception {
        CountDownLatch secondUpdateLatch = new CountDownLatch(2);
        AtomicInteger updateCount = new AtomicInteger(0);

        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("""
                                {
                                  "updates": [
                                    {
                                      "update_type": "message_created",
                                      "timestamp": 1700001000000,
                                      "message": {
                                        "sender": {
                                          "user_id": 99001,
                                          "name": "Bob",
                                          "is_bot": false,
                                          "last_activity_time": 1700000100000
                                        },
                                        "recipient": {"chat_id": 50001, "chat_type": "chat"},
                                        "timestamp": 1700001000000,
                                        "body": {"mid": "msg_err_001", "seq": 1, "text": "Test!"}
                                      }
                                    }
                                  ],
                                  "marker": null
                                }
                                """)));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .handler(update -> {
                    updateCount.incrementAndGet();
                    secondUpdateLatch.countDown();
                    throw new RuntimeException("Handler error");
                })
                .build();

        consumer.start();
        boolean reached = secondUpdateLatch.await(10, TimeUnit.SECONDS);
        consumer.stop();

        assertThat(reached).isTrue();
        assertThat(updateCount.get()).isGreaterThanOrEqualTo(2);
    }

    private static final String ONE_UPDATE_WITH_MARKER = """
            {
              "updates": [
                {"update_type": "bot_started", "timestamp": 1700001000000, "chat_id": 50001,
                 "user": {"user_id": 99001, "first_name": "Bob", "is_bot": false,
                          "last_activity_time": 1700000100000}}
              ],
              "marker": 7
            }
            """;

    @Test
    void throwingErrorHandlerDoesNotStopPollingOrSkipTheMarker() throws Exception {
        CountDownLatch twoUpdates = new CountDownLatch(2);
        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody(ONE_UPDATE_WITH_MARKER)));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .handler(update -> {
                    twoUpdates.countDown();
                    throw new RuntimeException("handler failure");
                })
                .onError(e -> {
                    throw new IllegalStateException("error handler failure");
                })
                .build();

        consumer.start();
        boolean reached = twoUpdates.await(10, TimeUnit.SECONDS);
        consumer.stop();

        assertThat(reached).isTrue();
        // The marker was advanced past the batch despite both handlers throwing.
        verify(moreThanOrExactly(1), getRequestedFor(urlPathEqualTo("/updates"))
                .withQueryParam("marker", equalTo("7")));
    }

    @Test
    void errorThrownByHandlerEndsPollingAndIsReflectedInIsRunning() throws Exception {
        CountDownLatch handled = new CountDownLatch(1);
        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody(ONE_UPDATE_WITH_MARKER)));

        MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                .api(api)
                .pollTimeout(1)
                .handler(update -> {
                    handled.countDown();
                    throw new AssertionError("fatal handler failure");
                })
                .build();

        consumer.start();
        assertThat(handled.await(10, TimeUnit.SECONDS)).isTrue();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
        while (consumer.isRunning() && System.nanoTime() < deadline) {
            Thread.onSpinWait();
        }

        assertThat(consumer.isRunning()).isFalse();
    }

    @Test
    void dispatchExecutorKeepsPollingWhileAHandlerIsBusy() throws Exception {
        stubFor(get(urlPathEqualTo("/updates"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody(ONE_UPDATE_WITH_MARKER)));
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch threeHandlersStarted = new CountDownLatch(3);
        List<Exception> errors = new CopyOnWriteArrayList<>();

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            MaxLongPollingConsumer consumer = MaxLongPollingConsumer.builder()
                    .api(api)
                    .pollTimeout(1)
                    .dispatchExecutor(executor)
                    .handler(update -> {
                        threeHandlersStarted.countDown();
                        try {
                            release.await();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                        throw new IllegalStateException("handler failure");
                    })
                    .onError(errors::add)
                    .build();

            consumer.start();
            // Three handlers blocked at once: the polling thread kept going without them.
            boolean concurrent = threeHandlersStarted.await(10, TimeUnit.SECONDS);
            consumer.stop();
            release.countDown();

            assertThat(concurrent).isTrue();
        }
        // Handler failures reach the error handler (a poll finishing after the executor closed adds a rejection).
        assertThat(errors).anyMatch(e -> e instanceof IllegalStateException);
    }
}
