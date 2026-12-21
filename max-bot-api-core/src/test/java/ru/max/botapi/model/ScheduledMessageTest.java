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

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;

class ScheduledMessageTest {

    @Test
    void fromPreservesContentAndDeliveryTime() {
        var link = new NewMessageLink(MessageLinkType.REPLY, "mid.original");
        var body = NewMessageBody.text("Tomorrow", TextFormat.HTML).withNotify(false).withLink(link);
        assertThat(NewScheduledMessageBody.from(body, 100L))
                .isEqualTo(new NewScheduledMessageBody("Tomorrow", null, link, false, TextFormat.HTML, 100L));
        assertThat(NewScheduledMessageBody.from(body.withAttachments(), 100L).attachments()).isEmpty();
        assertThatNullPointerException().isThrownBy(() -> NewScheduledMessageBody.from(null, 100L));
    }

    @Test
    void copiesAttachments() {
        var location = new LocationAttachmentRequest(1, 2);
        var attachments = new ArrayList<AttachmentRequest>(List.of(location));
        var body = new NewScheduledMessageBody(null, attachments, null, null, null, 100L);
        attachments.clear();
        assertThat(body.attachments()).containsExactly(location);
    }

    @Test
    void listDropsNullsAndCopiesMessages() {
        var channel = new MessageRecipient(-42L, ChatType.CHANNEL, null, null);
        var message = new ScheduledMessage(null, channel, 1L, null, null, null, null, null);
        var messages = new ArrayList<ScheduledMessage>();
        messages.add(null);
        messages.add(message);
        var result = new ScheduledMessageList(messages);
        messages.clear();
        assertThat(result.messages()).containsExactly(message);
        assertThat(new SendScheduledMessageResult(message).message()).isSameAs(message);
    }

    @Test
    void requiresRecipientAndResultFields() {
        assertThatNullPointerException().isThrownBy(() ->
                new ScheduledMessage(null, null, 1L, null, null, null, null, null));
        assertThatNullPointerException().isThrownBy(() -> new ScheduledMessageList(null));
        assertThatNullPointerException().isThrownBy(() -> new SendScheduledMessageResult(null));
    }
}
