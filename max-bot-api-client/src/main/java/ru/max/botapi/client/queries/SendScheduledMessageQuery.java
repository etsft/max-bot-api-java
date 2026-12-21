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

package ru.max.botapi.client.queries;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import ru.max.botapi.client.HttpMethod;
import ru.max.botapi.client.MaxClient;
import ru.max.botapi.client.MaxQuery;
import ru.max.botapi.model.NewScheduledMessageBody;
import ru.max.botapi.model.Nullable;
import ru.max.botapi.model.SendScheduledMessageResult;

/**
 * Query for {@code POST /scheduled-messages}. Choose exactly one of {@link #chatId(long)}
 * and {@link #userId(long)}. The server checks that the delivery time is in the future
 * and within 365 days of the creation of the scheduled message.
 *
 * <p>Each call to {@link #execute()} or {@link #enqueue()} uses a fresh UUID v4 unless
 * {@link #idempotencyKey(UUID)} was set. Automatic retries reuse the same key.</p>
 */
public class SendScheduledMessageQuery extends MaxQuery<SendScheduledMessageResult> {

    private @Nullable UUID idempotencyKey;

    /**
     * Creates a SendScheduledMessageQuery.
     *
     * @param client the MAX client to execute this query
     * @param body   the message body; must not be {@code null}
     */
    public SendScheduledMessageQuery(MaxClient client, NewScheduledMessageBody body) {
        super(client, "/scheduled-messages", HttpMethod.POST, SendScheduledMessageResult.class);
        this.body = Objects.requireNonNull(body, "body must not be null");
    }

    /**
     * Sets the recipient user ID (for direct messages).
     *
     * @param userId the user identifier
     * @return this query for chaining
     */
    public SendScheduledMessageQuery userId(long userId) {
        queryParams.put("user_id", String.valueOf(userId));
        return this;
    }

    /**
     * Sets the recipient chat ID.
     *
     * @param chatId the chat identifier
     * @return this query for chaining
     */
    public SendScheduledMessageQuery chatId(long chatId) {
        queryParams.put("chat_id", String.valueOf(chatId));
        return this;
    }

    /**
     * Sets whether to disable link preview in the message.
     *
     * @param disable {@code true} to disable link preview
     * @return this query for chaining
     */
    public SendScheduledMessageQuery disableLinkPreview(boolean disable) {
        queryParams.put("disable_link_preview", String.valueOf(disable));
        return this;
    }

    /**
     * Sets the same key for every execution of this query, for example when resuming
     * an earlier attempt to schedule the same message.
     *
     * @param key a version 4 UUID
     * @return this query for chaining
     * @throws IllegalArgumentException if the key is not a version 4 UUID
     */
    public SendScheduledMessageQuery idempotencyKey(UUID key) {
        Objects.requireNonNull(key, "key must not be null");
        if (key.version() != 4 || key.variant() != 2) {
            throw new IllegalArgumentException("key must be a version 4 UUID");
        }
        idempotencyKey = key;
        return this;
    }

    @Override
    protected void validateRequest() {
        if (queryParams.containsKey("chat_id") == queryParams.containsKey("user_id")) {
            throw new IllegalStateException("Specify exactly one of chatId or userId");
        }
    }

    @Override
    protected Map<String, String> requestHeaders() {
        UUID key = idempotencyKey == null ? UUID.randomUUID() : idempotencyKey;
        return Map.of("Idempotency-key", key.toString());
    }
}
