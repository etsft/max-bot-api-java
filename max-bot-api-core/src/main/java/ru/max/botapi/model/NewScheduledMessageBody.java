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

import java.util.List;
import java.util.Objects;

/**
 * Request body for scheduling a message or editing a scheduled message.
 * The server requires a future delivery time within 365 days of the original creation
 * of the scheduled message. Editing the message keeps the same deadline.
 *
 * @param text             message text
 * @param attachments      attachments, or an empty list to remove them on edit
 * @param link             link to another message (forward/reply)
 * @param notifyRecipients whether to notify recipients
 * @param format           text format (Markdown or HTML)
 * @param scheduledAt      scheduled delivery time in epoch milliseconds
 */
public record NewScheduledMessageBody(
        @Nullable String text,
        @Nullable List<AttachmentRequest> attachments,
        @Nullable NewMessageLink link,
        @Nullable Boolean notifyRecipients,
        @Nullable TextFormat format,
        long scheduledAt
) {

    /** Copies the attachments while preserving the distinction between absent and empty. */
    public NewScheduledMessageBody {
        attachments = attachments == null ? null : List.copyOf(attachments);
    }

    /**
     * Schedules the content of an ordinary message.
     *
     * @param body        message content
     * @param scheduledAt scheduled delivery time in epoch milliseconds
     * @return the scheduled request body
     */
    public static NewScheduledMessageBody from(NewMessageBody body, long scheduledAt) {
        Objects.requireNonNull(body, "body must not be null");
        return new NewScheduledMessageBody(body.text(), body.attachments(), body.link(),
                body.notifyRecipients(), body.format(), scheduledAt);
    }
}
