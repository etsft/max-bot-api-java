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

import java.util.List;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;

import ru.max.botapi.client.MaxApiException;
import ru.max.botapi.model.ChatAdmin;
import ru.max.botapi.model.ChatAdminsList;
import ru.max.botapi.model.ChatMember;
import ru.max.botapi.model.ChatMembersList;
import ru.max.botapi.model.ChatPermission;
import ru.max.botapi.model.SimpleQueryResult;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Operations that cannot be undone: membership changes, admin changes, leaving and deleting.
 *
 * <p>These run against {@code MAX_IT_DISPOSABLE_CHAT_ID} — a chat that is expected to be gone
 * afterwards — and only when {@code MAX_IT_DESTRUCTIVE=true}. Pointing the disposable chat at
 * the main test chat will destroy it; that is why it is a separate variable rather than a flag
 * on the existing one.</p>
 */
@Order(9)
@DisplayName("Live: destructive operations")
@SuppressWarnings("deprecation") // exercises the endpoints MAX no longer documents
class DestructiveLiveTest extends LiveTestBase {

    /** No user has this id, so removing them cannot affect anyone. */
    private static final long MISSING_USER_ID = Long.MAX_VALUE;

    /**
     * The code of a {@code deleteChat} refusal for lack of rights. Observed answer:
     * {@code {"success":false,"message":"Insufficient access rights to perform this action",
     * "code":"chat.denied"}}. MAX also answers {@code chat.denied} for {@code "Invalid chatId: 0"},
     * which is a wrong id — a configuration error or a broken {@code DeleteChatQuery} — and must
     * fail, so a message mentioning {@link #INVALID_CHAT_ID} is never a refusal.
     */
    private static final String CHAT_DENIED = "chat.denied";

    /** What the message of a refusal for lack of rights contains, for a response without a code. */
    private static final String ACCESS_RIGHTS = "access rights";

    /** What the message contains when {@code chat.denied} means a wrong chat id instead. */
    private static final String INVALID_CHAT_ID = "Invalid chatId";

    private static final int HTTP_FORBIDDEN = 403;

    private static final int HTTP_NOT_FOUND = 404;

    private long chatId;

    private ChatMember botMembership;

    /**
     * Skips every case unless the run explicitly opted into destruction.
     */
    @BeforeEach
    void requireOptIn() {
        Assumptions.assumeTrue(IntegrationConfig.destructive(),
                "destructive operations are disabled (set " + IntegrationConfig.DESTRUCTIVE
                        + "=true to run them)");
        chatId = IntegrationConfig.disposableChatId();
        requireSeparateChats(IntegrationConfig.DISPOSABLE_CHAT_ID, chatId);
        IntegrationConfig.optional(IntegrationConfig.DELETABLE_CHAT_ID).ifPresent(raw -> {
            long deletable = Long.parseLong(raw);
            assertThat(deletable)
                    .as("%s must differ from %s", IntegrationConfig.DELETABLE_CHAT_ID,
                            IntegrationConfig.DISPOSABLE_CHAT_ID)
                    .isNotEqualTo(chatId);
            requireSeparateChats(IntegrationConfig.DELETABLE_CHAT_ID, deletable);
        });
    }

    private static void requireSeparateChats(String variable, long id) {
        for (String protectedChat : List.of(IntegrationConfig.CHAT_ID, IntegrationConfig.CHANNEL_ID)) {
            IntegrationConfig.optional(protectedChat).ifPresent(raw ->
                    assertThat(id).as("%s must differ from %s", variable, protectedChat)
                            .isNotEqualTo(Long.parseLong(raw)));
        }
    }

    /**
     * Aborts when the bot is no longer in the disposable chat.
     *
     * <p>Called by the steps that operate on that chat rather than from {@code @BeforeEach}:
     * {@code deleteChat} works on a different chat and must not be held back by this one.</p>
     *
     * <p>A successful run consumes that chat: {@code leaveChat} is the last step and the bot
     * cannot come back on its own. Everything here then answers {@code chat.denied}, and
     * {@code leaveChat} answers success for a chat it is not in — a red run and a false green
     * that both describe the same spent fixture rather than a defect.</p>
     */
    private void requireDisposableChat() {
        try {
            botMembership = api().getMembership(chatId).execute();
        } catch (MaxApiException e) {
            Assumptions.abort(IntegrationConfig.DISPOSABLE_CHAT_ID + " (" + chatId + ") is not "
                    + "usable: " + e.getMessage() + ". Every destructive run ends with "
                    + "leaveChat, so the chat is spent: add the bot back as an administrator, "
                    + "or point the variable at a fresh chat.");
        }
    }

    /**
     * Aborts when the bot lacks the administrator right the step needs.
     *
     * <p>Membership alone is not enough — MAX answers {@code chat.denied} for a member without
     * the right — and the reply names no permission, so the check is made here where it can.</p>
     *
     * @param right the permission the step requires
     */
    private void requireRight(ChatPermission right) {
        List<ChatPermission> held = botMembership.permissions();
        Assumptions.assumeTrue(held != null && held.contains(right),
                () -> "the bot needs the " + right + " right in "
                        + IntegrationConfig.DISPOSABLE_CHAT_ID + " (" + chatId + "); it is "
                        + (botMembership.isAdmin() ? "an administrator holding " + held
                                : "not an administrator there"));
    }

    /**
     * Checks the configured account immediately before changing its rights or membership.
     *
     * @return the id of a regular member prepared by the operator
     */
    private long requireParticipant() {
        long userId = IntegrationConfig.userId();
        ChatMembersList found;
        try {
            found = api().getMembers(chatId).userIds(List.of(userId)).execute();
        } catch (MaxApiException e) {
            if (e.statusCode() == HTTP_NOT_FOUND) {
                return Assumptions.abort("Test user " + userId + " not found in disposable chat " + chatId);
            }
            throw e;
        }
        Assumptions.assumeTrue(found.members().stream().anyMatch(member ->
                        member.userId() == userId && !member.isAdmin() && !member.isOwner() && !member.isBot()),
                () -> "Add " + IntegrationConfig.USER_ID + " (" + userId + ") as a regular user to "
                        + IntegrationConfig.DISPOSABLE_CHAT_ID + " (" + chatId + ") before the run");
        return userId;
    }

    @Test
    @Order(1)
    @DisplayName("postAdmins then deleteAdmins for a prepared participant")
    void admins() {
        requireDisposableChat();
        requireRight(ChatPermission.ADD_ADMINS);
        long userId = requireParticipant();

        // MAX requires READ_ALL_MESSAGES when granting WRITE.
        ChatAdmin admin = new ChatAdmin(userId,
                List.of(ChatPermission.READ_ALL_MESSAGES, ChatPermission.WRITE));
        SimpleQueryResult promoted = api()
                .postAdmins(new ChatAdminsList(List.of(admin)), chatId)
                .execute();
        assertThat(promoted.success())
                .withFailMessage("postAdmins failed: %s", promoted.message())
                .isTrue();

        try {
            ChatMembersList admins = api().getAdmins(chatId).execute();
            assertThat(admins.members())
                    .extracting(ChatMember::userId)
                    .contains(userId);
        } finally {
            SimpleQueryResult demoted = api().deleteAdmins(chatId, userId).execute();
            assertThat(demoted.success())
                    .withFailMessage("deleteAdmins failed: %s", demoted.message())
                    .isTrue();
        }
    }

    @Test
    @Order(2)
    @DisplayName("removeMember removes the prepared user without blocking them")
    void membership() {
        Assumptions.assumeTrue(IntegrationConfig.removeMember(),
                "removing the test user requires " + IntegrationConfig.REMOVE_MEMBER + "=true");
        requireDisposableChat();
        requireRight(ChatPermission.ADD_REMOVE_MEMBERS);
        long userId = requireParticipant();

        SimpleQueryResult removed = api().removeMember(chatId, userId).block(false).execute();
        assertThat(removed.success())
                .withFailMessage("removeMember failed: %s", removed.message())
                .isTrue();
    }

    @Test
    @Order(3)
    @DisplayName("removeMember of a missing user answers success=false")
    void membershipOfMissingUser() {
        requireDisposableChat();
        requireRight(ChatPermission.ADD_REMOVE_MEMBERS);
        SimpleQueryResult removed = RefusalChecks.probe(
                "removeMember(" + MISSING_USER_ID + ") from " + chatId,
                () -> api().removeMember(chatId, MISSING_USER_ID).block(false).execute());

        RefusalChecks.assertRefusedWithCode(removed, "removeMember of a missing user");
    }

    @Test
    @Order(4)
    @DisplayName("deleteChat removes a separate deletable chat")
    void deleteChat() {
        // A separate chat on purpose: leaveChat below costs the bot its access to `chatId`,
        // after which it could no longer delete it. One chat cannot verify both endpoints.
        long deletableChatId = IntegrationConfig.deletableChatId();
        // chat.denied also answers a wrong chat id ("Invalid chatId: 0"). Ruling that out here
        // lets the code alone identify a refusal for lack of rights below.
        assertThat(deletableChatId)
                .as("%s must name a chat, not 0", IntegrationConfig.DELETABLE_CHAT_ID)
                .isNotZero();
        try {
            api().getChat(deletableChatId).execute();
        } catch (MaxApiException e) {
            // Only "this chat is not there for the bot" is about the variable; a bad token, a
            // rate limit or a server failure is reported as it is.
            if (e.statusCode() != HTTP_FORBIDDEN && e.statusCode() != HTTP_NOT_FOUND) {
                throw e;
            }
            throw new AssertionError(IntegrationConfig.DELETABLE_CHAT_ID + " (" + deletableChatId
                    + ") is not a chat the bot can see: " + e.getMessage() + ". Point it at a "
                    + "chat the bot is a member of.", e);
        }

        RecordingTransport.reset();
        SimpleQueryResult result = api().deleteChat(deletableChatId).execute();
        // Kept for diagnosis: the raw body shows what MAX actually sent with a refusal.
        System.out.println("deleteChat -> HTTP " + RecordingTransport.lastStatus()
                + " body=" + RecordingTransport.lastBody());

        // MAX answers HTTP 200 with success=false — a refusal, not an error — and the only
        // refusal that is about the environment rather than about this library is the one on
        // access rights. Checked twice with every right a bot can be granted: in a group chat
        // (read_all_messages, write, add_admins, add_remove_members, change_chat_info,
        // pin_message, edit_link, can_call) and in a channel, which adds edit and delete —
        // refused both times. What it lacks is ownership, and a bot cannot obtain that: the
        // Bot API has no method that creates a chat.
        if (isRefusal(result)) {
            Assumptions.abort("deleteChat was refused for " + IntegrationConfig.DELETABLE_CHAT_ID
                    + " (" + deletableChatId + "): code=" + result.code()
                    + ", message=" + result.message()
                    + ". The endpoint is undocumented and needs chat ownership, which a bot "
                    + "cannot obtain: no admin right unlocks it, in a chat or in a channel.");
        }
        assertThat(result.success())
                .withFailMessage("deleteChat failed: code=%s, message=%s",
                        result.code(), result.message())
                .isTrue();
    }

    /**
     * Tells whether {@code deleteChat} was refused for lack of rights, the one refusal that is
     * about the environment rather than about this library.
     *
     * <p>MAX answers it with {@code code} {@code chat.denied} and the message
     * {@code "Insufficient access rights to perform this action"}. The same code also comes with
     * {@code "Invalid chatId: 0"} — a wrong id, from the configuration or from a broken
     * {@code DeleteChatQuery} — which must fail rather than skip, so {@code chat.denied} counts
     * only when the message does not mention an invalid chat id. A response without a code, as
     * before schema 0.0.34, is recognised by "access rights" in the message. Any other
     * {@code success:false} fails the test with its code and message.</p>
     *
     * @param result the deleteChat result
     * @return {@code true} if it is a refusal to skip the test on
     */
    private static boolean isRefusal(SimpleQueryResult result) {
        if (result.success()) {
            return false;
        }
        if (result.code() != null) {
            return CHAT_DENIED.equals(result.code())
                    && (result.message() == null || !result.message().contains(INVALID_CHAT_ID));
        }
        return result.message() != null && result.message().contains(ACCESS_RIGHTS);
    }

    @Test
    @Order(5)
    @DisplayName("leaveChat removes the bot from the disposable chat")
    void leaveChat() {
        // Last: the bot loses access to `chatId` here, so nothing else can use it afterwards.
        requireDisposableChat();

        SimpleQueryResult result = api().leaveChat(chatId).execute();

        assertThat(result.success())
                .withFailMessage("leaveChat failed: %s", result.message())
                .isTrue();
    }
}
