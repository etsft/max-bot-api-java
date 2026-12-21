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

package ru.max.botapi.client;

import java.util.Collections;
import java.util.List;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import ru.max.botapi.model.ScheduledMessage;
import ru.max.botapi.testsupport.TestSerializers;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.equalTo;
import static com.github.tomakehurst.wiremock.client.WireMock.get;
import static com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import static ru.max.botapi.testsupport.FixtureLoader.loadFixture;

/** WireMock tests for {@code /scheduled-messages}. */
@WireMockTest
class ScheduledMessagesApiTest {

    private static final String PATH = "/scheduled-messages";
    private static final String MESSAGE = loadFixture("scheduled-message.json");
    private static final String TOKEN = "test-token";

    private JdkHttpMaxTransportClient transport;
    private MaxBotAPI api;

    @BeforeEach
    void setUp(WireMockRuntimeInfo wmInfo) {
        MaxClientConfig config = MaxClientConfig.builder()
                .baseUrl(wmInfo.getHttpBaseUrl())
                .enableRateLimiting(false)
                .maxRetries(1)
                .build();
        transport = new JdkHttpMaxTransportClient(TOKEN, config);
        api = new MaxBotAPI(new MaxClient(transport, TestSerializers.create(), config));
    }

    @AfterEach
    void closeTransport() {
        transport.close();
    }

    @Test
    void listsScheduledMessagesByChatAndTimeRange() {
        stubFor(get(urlPathEqualTo(PATH))
                .withHeader("Authorization", equalTo(TOKEN))
                .withQueryParam("chat_id", equalTo("-42"))
                .withQueryParam("count", equalTo("100"))
                .withQueryParam("after", equalTo("1799999999999"))
                .withQueryParam("before", equalTo("1800000000001"))
                .willReturn(aResponse().withBody("{\"messages\":[null," + MESSAGE + "]}")));

        var result = api.getScheduledMessages().count(100).after(1799999999999L)
                .before(1800000000001L).chatId(-42).execute();

        assertThat(result.messages()).singleElement().satisfies(message -> {
            assertThat(message.recipient().chatId()).isEqualTo(-42L);
            assertThat(message.body().mid()).isEqualTo("mid.scheduled");
            assertThat(message.scheduledAt()).isEqualTo(1800000000000L);
        });
    }

    @Test
    void listsScheduledMessagesByIds() {
        stubFor(get(urlPathEqualTo(PATH))
                .withQueryParam("message_ids", equalTo("mid.1,mid.2"))
                .willReturn(aResponse().withBody("{\"messages\":[]}")));

        var result = api.getScheduledMessages().messageIds(List.of("mid.1", "mid.2")).enqueue().join();
        assertThat(result.messages()).isEmpty();
    }

    @Test
    void requiresExactlyOneSelectorBeforeDispatch() {
        var query = api.getScheduledMessages();
        assertThatIllegalStateException().isThrownBy(query::execute);
        assertThatIllegalStateException().isThrownBy(query::enqueue);
        query.messageIds(List.of("mid.1")).chatId(42);
        assertThatIllegalStateException().isThrownBy(query::execute);
        assertThatIllegalStateException().isThrownBy(query::enqueue);
        verify(0, getRequestedFor(urlPathEqualTo(PATH)));
    }

    @Test
    void validatesCountAndMessageIds() {
        var query = api.getScheduledMessages();
        assertThatIllegalArgumentException().isThrownBy(() -> query.count(0));
        assertThatIllegalArgumentException().isThrownBy(() -> query.count(101));
        assertThat(query.count(1).queryParams()).containsEntry("count", "1");
        assertThatNullPointerException().isThrownBy(() -> query.messageIds(null));
        assertThatNullPointerException().isThrownBy(() -> query.messageIds(Collections.singletonList(null)));
        assertThatIllegalArgumentException().isThrownBy(() -> query.messageIds(List.of()));
        assertThatIllegalArgumentException().isThrownBy(() -> query.messageIds(List.of(" ")));
        assertThatIllegalArgumentException().isThrownBy(() -> query.messageIds(List.of("mid.1,mid.2")));
        assertThatIllegalArgumentException().isThrownBy(() -> query.messageIds(Collections.nCopies(51, "m")));
        assertThat(query.messageIds(Collections.nCopies(50, "m")).queryParams())
                .containsEntry("message_ids", "m,".repeat(49) + "m");
    }

    @Test
    void retrievesOneScheduledMessage() {
        stubFor(get(urlPathEqualTo(PATH + "/mid.scheduled"))
                .withHeader("Authorization", equalTo(TOKEN))
                .willReturn(aResponse().withBody(MESSAGE)));
        ScheduledMessage message = api.getScheduledMessageById("mid.scheduled").execute();
        assertThat(message.body().text()).isEqualTo("Tomorrow");
        assertThat(message.scheduledAt()).isEqualTo(1800000000000L);
        assertThat(api.getScheduledMessageById("mid.a/b ?#").path()).isEqualTo(PATH + "/mid.a%2Fb%20%3F%23");
        assertThatNullPointerException().isThrownBy(() -> api.getScheduledMessageById(null));
        assertThatIllegalArgumentException().isThrownBy(() -> api.getScheduledMessageById(" "));
    }

    @Test
    void exposesMissingMessageError() {
        stubFor(get(urlPathEqualTo(PATH + "/mid.missing"))
                .willReturn(aResponse().withStatus(404).withBody("{\"code\":\"message.not.found\"}")));
        assertThatThrownBy(() -> api.getScheduledMessageById("mid.missing").execute())
                .isInstanceOfSatisfying(MaxApiException.class, error -> {
                    assertThat(error.statusCode()).isEqualTo(404);
                    assertThat(error.errorCode()).isEqualTo("message.not.found");
                });
    }
}
