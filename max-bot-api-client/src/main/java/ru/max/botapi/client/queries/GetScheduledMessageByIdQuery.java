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

import ru.max.botapi.client.HttpMethod;
import ru.max.botapi.client.MaxClient;
import ru.max.botapi.client.MaxQuery;
import ru.max.botapi.model.ScheduledMessage;

/**
 * Query for {@code GET /scheduled-messages/{messageId}} — retrieves a specific scheduled message by its ID.
 *
 * <p>Example usage:</p>
 * <pre>{@code
 * ScheduledMessage message = api.getScheduledMessageById("mid.abc123").execute();
 * }</pre>
 */
public class GetScheduledMessageByIdQuery extends MaxQuery<ScheduledMessage> {

    /**
     * Creates a GetScheduledMessageByIdQuery.
     *
     * @param client    the MAX client to execute this query
     * @param messageId the nonblank message identifier
     */
    public GetScheduledMessageByIdQuery(MaxClient client, String messageId) {
        super(client, "/scheduled-messages/" + PathSegments.encode(ScheduledMessageIds.requireId(messageId)),
                HttpMethod.GET, ScheduledMessage.class);
    }
}
