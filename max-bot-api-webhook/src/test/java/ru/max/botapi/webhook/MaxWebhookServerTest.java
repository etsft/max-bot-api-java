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

package ru.max.botapi.webhook;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import ru.max.botapi.client.JdkHttpMaxTransportClient;
import ru.max.botapi.client.MaxBotAPI;
import ru.max.botapi.client.MaxClient;
import ru.max.botapi.client.MaxClientConfig;
import ru.max.botapi.client.MaxOperationFailedException;
import ru.max.botapi.core.MaxSerializer;
import ru.max.botapi.model.BotAddedUpdate;
import ru.max.botapi.model.BotAdminPermissionsChangedUpdate;
import ru.max.botapi.model.BotRemovedUpdate;
import ru.max.botapi.model.MessageCreatedUpdate;
import ru.max.botapi.model.ScheduledMessageFailedUpdate;
import ru.max.botapi.model.Update;
import ru.max.botapi.testsupport.TestSerializers;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.delete;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static ru.max.botapi.testsupport.FixtureLoader.loadFixture;

/**
 * Tests for {@link MaxWebhookServer}.
 */
@WireMockTest
class MaxWebhookServerTest {

    private static final String CONTENT_JSON = "application/json";
    private static final String UPDATE_JSON = """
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
                "body": {"mid": "wh_msg_001", "seq": 1, "text": "Webhook test"}
              }
            }
            """;

    private MaxWebhookServer server;
    private HttpClient httpClient;

    @BeforeEach
    void setUp() throws IOException {
        httpClient = HttpClient.newHttpClient();
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.close();
        }
    }

    static Stream<Arguments> webhookUpdates() {
        return Stream.of(
                Arguments.of(UPDATE_JSON, MessageCreatedUpdate.class),
                Arguments.of(loadFixture("updates/bot-added-channel.json"), BotAddedUpdate.class),
                Arguments.of(loadFixture("updates/bot-removed-channel.json"), BotRemovedUpdate.class),
                Arguments.of(loadFixture("updates/bot-admin-permissions-changed.json"),
                        BotAdminPermissionsChangedUpdate.class));
    }

    @ParameterizedTest
    @MethodSource("webhookUpdates")
    void receivesUpdateFromPost(String json, Class<? extends Update> expectedType) throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        CopyOnWriteArrayList<Update> received = new CopyOnWriteArrayList<>();

        server = MaxWebhookServer.builder()
                .handler(update -> {
                    received.add(update);
                    latch.countDown();
                })
                .serializer(TestSerializers.create())
                .port(0)
                .build();
        server.start();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/webhook"))
                .header("Content-Type", CONTENT_JSON)
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        boolean handlerCalled = latch.await(5, TimeUnit.SECONDS);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(handlerCalled).isTrue();
        assertThat(received).hasSize(1);
        assertThat(received.getFirst()).isInstanceOf(expectedType);
    }

    @Test
    void rejects405OnGetRequest() throws Exception {
        server = MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .port(0)
                .build();
        server.start();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/webhook"))
                .GET()
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(405);
    }

    @Test
    void rejectsInvalidSecret() throws Exception {
        server = MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .secret("my-secret")
                .port(0)
                .build();
        server.start();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/webhook"))
                .header("Content-Type", CONTENT_JSON)
                .header("X-Max-Bot-Api-Secret", "wrong-secret")
                .POST(HttpRequest.BodyPublishers.ofString(UPDATE_JSON))
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void acceptsValidSecret() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);

        server = MaxWebhookServer.builder()
                .handler(update -> latch.countDown())
                .serializer(TestSerializers.create())
                .secret("my-secret")
                .port(0)
                .build();
        server.start();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/webhook"))
                .header("Content-Type", CONTENT_JSON)
                .header("X-Max-Bot-Api-Secret", "my-secret")
                .POST(HttpRequest.BodyPublishers.ofString(UPDATE_JSON))
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        boolean called = latch.await(5, TimeUnit.SECONDS);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(called).isTrue();
    }

    @Test
    void rejectsBodyLargerThanTheLimitWithoutCallingTheHandler() throws Exception {
        CopyOnWriteArrayList<Update> received = new CopyOnWriteArrayList<>();
        int size = UPDATE_JSON.getBytes(StandardCharsets.UTF_8).length;
        server = MaxWebhookServer.builder()
                .handler(received::add)
                .serializer(TestSerializers.create())
                .maxBodySize(size - 1)
                .port(0)
                .build();
        server.start();

        HttpResponse<String> response = postUpdate();

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(received).isEmpty();
    }

    @Test
    void acceptsBodyExactlyAtTheLimit() throws Exception {
        CopyOnWriteArrayList<Update> received = new CopyOnWriteArrayList<>();
        int size = UPDATE_JSON.getBytes(StandardCharsets.UTF_8).length;
        server = MaxWebhookServer.builder()
                .handler(received::add)
                .serializer(TestSerializers.create())
                .maxBodySize(size)
                .port(0)
                .build();
        server.start();

        HttpResponse<String> response = postUpdate();

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(received).hasSize(1);
    }

    @Test
    void maxBodySizeMustBePositive() {
        assertThatThrownBy(() -> MaxWebhookServer.builder().maxBodySize(0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void deliversScheduledMessageFailureToHandler() throws Exception {
        var received = new CopyOnWriteArrayList<Update>();
        server = MaxWebhookServer.builder()
                .handler(received::add)
                .serializer(TestSerializers.create())
                .port(0)
                .build();
        server.start();

        var response = postUpdate(loadFixture("updates/scheduled-message-failed.json"));
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(received).containsExactly(new ScheduledMessageFailedUpdate(
                1799999900000L, "mid.scheduled", -42, 17, 1));
    }

    private HttpResponse<String> postUpdate() throws Exception {
        return postUpdate(UPDATE_JSON);
    }

    private HttpResponse<String> postUpdate(String body) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/webhook"))
                .header("Content-Type", CONTENT_JSON)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void returnsOkOnHandlerException() throws Exception {
        server = MaxWebhookServer.builder()
                .handler(update -> {
                    throw new RuntimeException("Handler error");
                })
                .serializer(TestSerializers.create())
                .port(0)
                .build();
        server.start();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/webhook"))
                .header("Content-Type", CONTENT_JSON)
                .POST(HttpRequest.BodyPublishers.ofString(UPDATE_JSON))
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
    }

    @Test
    void registerWebhookCallsSubscribeApi(WireMockRuntimeInfo wmInfo) throws Exception {
        stubFor(post(urlPathEqualTo("/subscriptions"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("{\"success\": true}")));

        MaxBotAPI api = createApi(wmInfo);

        server = MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .port(0)
                .build();
        server.start();

        server.register(api, "https://example.com/webhook", null);

        verify(postRequestedFor(urlPathEqualTo("/subscriptions")));
    }

    @Test
    void unregisterWebhookCallsUnsubscribeApi(WireMockRuntimeInfo wmInfo) throws Exception {
        stubFor(delete(urlPathEqualTo("/subscriptions"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("{\"success\": true}")));

        MaxBotAPI api = createApi(wmInfo);

        server = MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .port(0)
                .build();
        server.start();

        server.unregister(api, "https://example.com/webhook");

        verify(com.github.tomakehurst.wiremock.client.WireMock.deleteRequestedFor(
                urlPathEqualTo("/subscriptions")));
    }

    @Test
    void registerFailsWhenMaxRejectsTheSubscription(WireMockRuntimeInfo wmInfo) {
        // MAX can refuse with HTTP 200 and success=false.
        stubFor(post(urlPathEqualTo("/subscriptions"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("{\"success\": false, \"message\": \"Registration denied\"}")));

        MaxBotAPI api = createApi(wmInfo);
        server = MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .port(0)
                .build();

        assertThatThrownBy(() -> server.register(api, "https://example.com/webhook", null))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("MAX API rejected webhook registration: message=Registration denied")
                .isInstanceOfSatisfying(MaxOperationFailedException.class, e -> {
                    assertThat(e.errorCode()).isNull();
                    assertThat(e.errorMessage()).isEqualTo("Registration denied");
                });
    }

    @Test
    void unregisterFailsWhenMaxRejectsIt(WireMockRuntimeInfo wmInfo) {
        stubFor(delete(urlPathEqualTo("/subscriptions"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody("{\"success\": false, \"message\": \"Not subscribed\"}")));

        MaxBotAPI api = createApi(wmInfo);
        server = MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .port(0)
                .build();

        assertThatThrownBy(() -> server.unregister(api, "https://example.com/webhook"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Not subscribed");
    }

    @Test
    void unregisterRefusalCarriesTheCode(WireMockRuntimeInfo wmInfo) {
        // Recorded from MAX for a URL that was never subscribed.
        stubFor(delete(urlPathEqualTo("/subscriptions"))
                .willReturn(aResponse()
                        .withHeader("Content-Type", CONTENT_JSON)
                        .withBody(loadFixture("simple-result-failure.json"))));

        MaxBotAPI api = createApi(wmInfo);
        server = MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .port(0)
                .build();

        assertThatThrownBy(() -> server.unregister(api, "https://example.invalid/max-bot/live-test"))
                .isInstanceOfSatisfying(MaxOperationFailedException.class, e -> {
                    assertThat(e.errorCode()).isEqualTo("not.found");
                    assertThat(e.errorMessage())
                            .isEqualTo("Subscription https://example.invalid/max-bot/live-test is not found");
                    assertThat(e).hasMessageContaining("MAX API rejected webhook unregistration")
                            .hasMessageContaining("code=not.found");
                });
    }

    @Test
    void dispatchExecutor_answersBeforeTheHandlerFinishes() throws Exception {
        // MAX gives the endpoint 30 seconds; with an executor the answer must not wait for
        // the handler at all.
        CountDownLatch release = new CountDownLatch(1);
        CountDownLatch handled = new CountDownLatch(1);

        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                server = MaxWebhookServer.builder()
                        .handler(update -> {
                            try {
                                release.await();
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                            }
                            handled.countDown();
                        })
                        .serializer(TestSerializers.create())
                        .port(0)
                        .dispatchExecutor(executor)
                        .build();
                server.start();

                HttpRequest request = HttpRequest.newBuilder()
                        .uri(URI.create(baseUrl() + "/webhook"))
                        .header("Content-Type", CONTENT_JSON)
                        .POST(HttpRequest.BodyPublishers.ofString(UPDATE_JSON))
                        .build();

                HttpResponse<String> response = httpClient
                        .sendAsync(request, HttpResponse.BodyHandlers.ofString())
                        .get(5, TimeUnit.SECONDS);

                assertThat(response.statusCode()).isEqualTo(200);
                assertThat(handled.getCount()).isEqualTo(1);
            } finally {
                release.countDown();
            }
            assertThat(handled.await(5, TimeUnit.SECONDS)).isTrue();
        }
    }

    private MaxBotAPI createApi(WireMockRuntimeInfo wmInfo) {
        MaxClientConfig config = MaxClientConfig.builder()
                .baseUrl(wmInfo.getHttpBaseUrl())
                .enableRateLimiting(false)
                .maxRetries(0)
                .build();
        MaxSerializer serializer = TestSerializers.create();
        JdkHttpMaxTransportClient transport = new JdkHttpMaxTransportClient("test-token", config);
        MaxClient client = new MaxClient(transport, serializer, config);
        return new MaxBotAPI(client);
    }

    @Test
    void getPortAndPathReflectConfiguration() throws Exception {
        server = MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .port(0)
                .path("/mypath")
                .build();
        assertThat(server.getPort()).isZero();
        server.start();

        // port(0) binds any free port; getPort() then reports the bound one.
        assertThat(server.getPort()).isPositive();
        assertThat(server.getPath()).isEqualTo("/mypath");
    }

    @Test
    void builderPathValidationRejectsPathWithoutLeadingSlash() {
        assertThatThrownBy(() -> MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .path("noSlash")
                .build())
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void missingSecretHeaderReturns401WhenSecretConfigured() throws Exception {
        server = MaxWebhookServer.builder()
                .handler(update -> {
                })
                .serializer(TestSerializers.create())
                .secret("my-secret")
                .port(0)
                .build();
        server.start();

        // send request without any secret header at all
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/webhook"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(UPDATE_JSON))
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(401);
    }

    @Test
    void timingSafeComparisonRejectsNullSecretHeader() throws Exception {
        // Ensure that a request with no secret header returns 401 (null-safe path through
        // constantTimeEquals) and does not throw NullPointerException.
        server = MaxWebhookServer.builder()
                .handler(update -> { })
                .serializer(TestSerializers.create())
                .secret("safe-secret")
                .port(0)
                .build();
        server.start();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(baseUrl() + "/webhook"))
                .header("Content-Type", "application/json")
                // No X-Max-Bot-Api-Secret header — headerSecret will be null
                .POST(HttpRequest.BodyPublishers.ofString(UPDATE_JSON))
                .build();

        HttpResponse<String> response = httpClient.send(request,
                HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(401);
    }

    /** The started server's URL; binding port 0 leaves no window for another process to take the port. */
    private String baseUrl() {
        return "http://localhost:" + server.getPort();
    }
}
