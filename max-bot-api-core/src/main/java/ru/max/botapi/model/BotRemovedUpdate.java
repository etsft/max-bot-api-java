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
 * Update: the bot was removed from a chat.
 *
 * @param timestamp event timestamp (epoch millis)
 * @param chatId    chat where the bot was removed
 * @param user      the user who removed the bot, or {@code null} if omitted for a channel
 * @param isChannel {@code true} if removed from a channel
 */
public record BotRemovedUpdate(
        long timestamp,
        long chatId,
        @Nullable User user,
        boolean isChannel
) implements Update {

    /** {@inheritDoc} */
    @Override
    public String updateType() {
        return "bot_removed";
    }

    /**
     * Creates a BotRemovedUpdate.
     *
     * @param user required unless {@code isChannel} is true
     */
    public BotRemovedUpdate {
        if (!isChannel) {
            Objects.requireNonNull(user, "user must not be null");
        }
    }
}
