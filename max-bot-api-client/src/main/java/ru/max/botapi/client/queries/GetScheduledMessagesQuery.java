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

import java.util.List;
import java.util.Objects;

import ru.max.botapi.client.HttpMethod;
import ru.max.botapi.client.MaxClient;
import ru.max.botapi.client.MaxQuery;
import ru.max.botapi.model.ScheduledMessageList;

/**
 * Query for {@code GET /scheduled-messages}.
 * Supply either a chat ID with optional pagination or a list of message IDs.
 */
public class GetScheduledMessagesQuery extends MaxQuery<ScheduledMessageList> {

    /**
     * Creates a GetScheduledMessagesQuery.
     *
     * @param client the MAX client to execute this query
     */
    public GetScheduledMessagesQuery(MaxClient client) {
        super(client, "/scheduled-messages", HttpMethod.GET, ScheduledMessageList.class);
    }

    /**
     * Retrieves messages scheduled for the given chat.
     *
     * @param chatId the chat identifier
     * @return this query for chaining
     */
    public GetScheduledMessagesQuery chatId(long chatId) {
        queryParams.put("chat_id", String.valueOf(chatId));
        return this;
    }

    /**
     * Retrieves specific scheduled messages by ID.
     *
     * @param messageIds between 1 and 50 message identifiers
     * @return this query for chaining
     */
    public GetScheduledMessagesQuery messageIds(List<String> messageIds) {
        Objects.requireNonNull(messageIds, "messageIds must not be null");
        if (messageIds.isEmpty() || messageIds.size() > 50) {
            throw new IllegalArgumentException("messageIds must contain between 1 and 50 identifiers");
        }
        for (String id : messageIds) {
            ScheduledMessageIds.requireId(id);
            if (id.contains(",")) {
                throw new IllegalArgumentException("message IDs must contain no commas");
            }
        }
        queryParams.put("message_ids", String.join(",", messageIds));
        return this;
    }

    /**
     * Filters a chat's scheduled messages by the start of the delivery window.
     *
     * @param after the start time in epoch milliseconds
     * @return this query for chaining
     */
    public GetScheduledMessagesQuery after(long after) {
        queryParams.put("after", String.valueOf(after));
        return this;
    }

    /**
     * Filters a chat's scheduled messages by the end of the delivery window.
     *
     * @param before the end time in epoch milliseconds
     * @return this query for chaining
     */
    public GetScheduledMessagesQuery before(long before) {
        queryParams.put("before", String.valueOf(before));
        return this;
    }

    /**
     * Limits the number of messages returned when filtering by {@code chat_id} only.
     *
     * @param count maximum number of messages, between 1 and 100
     * @return this query for chaining
     */
    public GetScheduledMessagesQuery count(int count) {
        if (count < 1 || count > 100) {
            throw new IllegalArgumentException("count must be between 1 and 100");
        }
        queryParams.put("count", String.valueOf(count));
        return this;
    }

    @Override
    protected void validateRequest() {
        boolean byId = queryParams.containsKey("message_ids");
        if (byId == queryParams.containsKey("chat_id")) {
            throw new IllegalStateException("Specify exactly one of chatId or messageIds");
        }
    }
}
