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

package ru.max.botapi.model;

import java.util.Objects;

/**
 * A message scheduled for delivery.
 *
 * @param sender      the sender (null for anonymous channel posts)
 * @param recipient   the recipient chat/user
 * @param timestamp   message timestamp (epoch millis)
 * @param link        link to a forwarded/replied message
 * @param body        the message content; {@code null} when the message does nothing but
 *                    forward another one, whose content is then in {@link #link()}
 * @param stat        view statistics (null for non-channel messages)
 * @param url         public URL of the message (null for private chats)
 * @param scheduledAt scheduled delivery time in epoch milliseconds, possibly absent in updates
 */
public record ScheduledMessage(
        @Nullable User sender,
        MessageRecipient recipient,
        long timestamp,
        @Nullable LinkedMessage link,
        @Nullable MessageBody body,
        @Nullable MessageStat stat,
        @Nullable String url,
        @Nullable Long scheduledAt
) {

    /**
     * Creates a ScheduledMessage.
     *
     * @param recipient must not be {@code null}
     */
    public ScheduledMessage {
        Objects.requireNonNull(recipient, "recipient must not be null");
    }
}
