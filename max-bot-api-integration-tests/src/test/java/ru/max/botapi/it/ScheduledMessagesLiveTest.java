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

package ru.max.botapi.it;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import ru.max.botapi.client.MaxApiException;
import ru.max.botapi.client.MaxRequest;
import ru.max.botapi.model.ChatPermission;
import ru.max.botapi.model.NewMessageBody;
import ru.max.botapi.model.NewScheduledMessageBody;
import ru.max.botapi.model.ScheduledMessage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/**
 * Schedules a single post in MAX_IT_CHANNEL_ID a week ahead, moves it one day
 * further out and cancels it immediately. No webhook subscription is required.
 */
@Order(13)
@DisplayName("Live scheduled messages")
class ScheduledMessagesLiveTest extends LiveTestBase {

    private static final ObjectMapper MAPPER = JsonMapper.builder().build();
    private static final long TOLERANCE = Duration.ofMinutes(5).toMillis();

    private final String text = "Scheduled message integration test " + UUID.randomUUID();
    private final String editedText = text + " (edited)";
    private long channelId;
    private String verifiedId;
    private boolean removed;

    @Test
    @DisplayName("schedule, read, reschedule and cancel a channel post")
    void scheduledMessageLifecycle() {
        channelId = IntegrationConfig.channelId();
        var member = api().getMembership(channelId).execute();
        var required = List.of(ChatPermission.READ_ALL_MESSAGES, ChatPermission.WRITE,
                ChatPermission.EDIT, ChatPermission.DELETE);
        Assumptions.assumeTrue(member.isAdmin() && member.permissions() != null
                        && member.permissions().stream().map(ChatPermission::canonical).toList().containsAll(required),
                "The bot must be an administrator of MAX_IT_CHANNEL_ID with read_all_messages, write, edit and delete");
        long firstTime = Instant.now().plus(7, ChronoUnit.DAYS).truncatedTo(ChronoUnit.MINUTES).toEpochMilli();
        long secondTime = firstTime + Duration.ofDays(1).toMillis();

        System.out.println("Scheduling '" + text + "' in channel " + channelId + " for "
                + Instant.ofEpochMilli(firstTime) + ", then moving it to " + Instant.ofEpochMilli(secondTime));
        try {
            var body = NewScheduledMessageBody.from(NewMessageBody.text(text), firstTime);
            var created = write(() -> api().sendScheduledMessage(body).chatId(channelId).execute().message());
            String firstId = checkMessage(created, channelId, text, firstTime);
            assertThat(response().path("message").path("body").path("mid").asString()).isEqualTo(firstId);

            var fetched = api().getScheduledMessageById(firstId).execute();
            assertThat(checkMessage(fetched, channelId, text, firstTime)).isEqualTo(firstId);

            var page = api().getScheduledMessages().messageIds(List.of(firstId)).execute();
            assertThat(page.messages()).singleElement().satisfies(message ->
                    assertThat(checkMessage(message, channelId, text, firstTime)).isEqualTo(firstId));

            var edit = NewScheduledMessageBody.from(NewMessageBody.text(editedText), secondTime);
            var edited = write(() -> api().editScheduledMessage(edit, firstId).execute());
            String latestId = checkMessage(edited, channelId, editedText, secondTime);
            assertThat(latestId).isNotEqualTo(firstId);
            assertThat(edited.scheduledAt()).isGreaterThan(created.scheduledAt());
            assertThat(response().path("body").path("mid").asString()).isEqualTo(latestId);

            cancel(latestId);
            assertThat(removed).as("DELETE returned %s", RecordingTransport.lastBody()).isTrue();
            JsonNode success = response().path("success");
            assertThat(success.isBoolean()).isTrue();
            assertThat(success.asBoolean()).isTrue();

            verifyCancelled(latestId);
        } finally {
            if (!removed) {
                cancelLeftover(firstTime, secondTime);
            }
        }
    }

    private void verifyCancelled(String id) {
        RecordingTransport.reset();
        try {
            assertThatThrownBy(() -> api().getScheduledMessageById(id).execute())
                    .isInstanceOfSatisfying(MaxApiException.class, error -> {
                        assertThat(error.statusCode()).isEqualTo(404);
                        assertThat(error.errorCode()).isEqualTo("not.found");
                    });
        } finally {
            // A 200 contradicts the DELETE even if the GET response failed to deserialize.
            if (RecordingTransport.lastStatus() == 200) {
                removed = false;
                verifiedId = null;
                cleanUp("verify remaining post " + text, () -> rememberId(response()));
            }
        }
    }

    // Capture the current ID before any assertions, even if the adapter rejects the response.
    private ScheduledMessage write(Supplier<ScheduledMessage> operation) {
        pauseBeforeWrite();
        RecordingTransport.reset();
        try {
            ScheduledMessage message = operation.get();
            if (message.body() != null && Long.valueOf(channelId).equals(message.recipient().chatId())
                    && ours(message.body().text()) && !message.body().mid().isBlank()) {
                verifiedId = message.body().mid();
            }
            return message;
        } catch (RuntimeException e) {
            cleanUp("recover ID for " + text, () -> {
                JsonNode root = MAPPER.readTree(RecordingTransport.lastBody());
                rememberId(root.has("message") ? root.path("message") : root);
            });
            throw e;
        }
    }

    private boolean ours(String content) {
        return text.equals(content) || editedText.equals(content);
    }

    private boolean rememberId(JsonNode message) {
        JsonNode body = message.path("body");
        String mid = body.path("mid").asString("");
        if (!mid.isBlank() && ours(body.path("text").asString(""))
                && message.path("recipient").path("chat_id").asLong() == channelId) {
            verifiedId = mid;
            return true;
        }
        return false;
    }

    private static String checkMessage(ScheduledMessage message, long channelId, String text, long scheduledAt) {
        ModelAssertions.assertFullyMapped(message);
        assertThat(message.recipient().chatId()).isEqualTo(channelId);
        assertThat(message.body()).isNotNull();
        assertThat(message.body().text()).isEqualTo(text);
        assertThat(message.body().mid()).isNotBlank();
        assertThat(message.scheduledAt()).isCloseTo(scheduledAt, within(TOLERANCE));
        return message.body().mid();
    }

    private static JsonNode response() {
        assertThat(RecordingTransport.lastStatus()).isEqualTo(200);
        return MAPPER.readTree(RecordingTransport.lastBody());
    }

    private static void pauseBeforeWrite() {
        try {
            Thread.sleep(550); // Keep writes, including cleanup, below two per second.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted before writing to the channel", e);
        }
    }

    private void cancel(String id) {
        pauseBeforeWrite();
        removed = api().deleteScheduledMessage(id).execute().success();
    }

    private void cancelLeftover(long firstTime, long secondTime) {
        // A previous interruption would otherwise abort every throttle delay and HTTP request.
        boolean interrupted = Thread.interrupted();
        try {
            if (verifiedId != null) {
                cleanUp("cancel " + text + " (" + verifiedId + ")", () -> cancel(verifiedId));
            }
            // A failed PUT may have changed the ID. Also try an unfiltered page if MAX rejects the time range.
            for (long time : List.of(secondTime, firstTime, 0L)) {
                if (removed) {
                    return;
                }
                interrupted |= Thread.interrupted();
                cleanUp("find and cancel " + text, () -> findAndCancel(time));
            }
        } finally {
            if (interrupted) {
                Thread.currentThread().interrupt();
            }
            if (!removed) {
                System.out.println("WARNING: cancellation unconfirmed. Check channel " + channelId
                        + " at " + Instant.ofEpochMilli(firstTime) + " and " + Instant.ofEpochMilli(secondTime)
                        + " and manually cancel any remaining scheduled post tagged '" + text + "'.");
            }
        }
    }

    private void findAndCancel(long time) {
        var query = api().getScheduledMessages().chatId(channelId).count(100);
        if (time != 0) {
            query.after(time - TOLERANCE).before(time + TOLERANCE);
        }
        // Use the raw list so model drift cannot prevent cancellation.
        var request = new MaxRequest(query.method(), query.path(), query.queryParams(), null, Map.of());
        var list = live.transport().execute(request);
        if (list.statusCode() == 200) {
            for (JsonNode message : MAPPER.readTree(list.body()).path("messages")) {
                if (rememberId(message)) {
                    cancel(verifiedId);
                    return;
                }
            }
        }
    }
}
