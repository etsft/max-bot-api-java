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
 * Delivery of a scheduled message failed.
 * MAX currently delivers this event for channels via webhook.
 *
 * @param timestamp event timestamp (epoch millis)
 * @param messageId ID of the scheduled message
 * @param chatId    destination chat
 * @param userId    user who scheduled the message
 * @param reason    failure code (1 means retries exhausted), if supplied
 */
public record ScheduledMessageFailedUpdate(
        long timestamp,
        String messageId,
        long chatId,
        long userId,
        @Nullable Integer reason
) implements Update {

    /** {@inheritDoc} */
    @Override
    public String updateType() {
        return "scheduled_message_failed";
    }

    /**
     * Creates a ScheduledMessageFailedUpdate.
     *
     * @param messageId must not be {@code null}
     */
    public ScheduledMessageFailedUpdate {
        Objects.requireNonNull(messageId, "messageId must not be null");
    }
}
