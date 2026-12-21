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

package ru.max.botapi.client;

import java.util.Objects;

import ru.max.botapi.client.queries.AnswerOnCallbackQuery;
import ru.max.botapi.client.queries.DeleteAdminsQuery;
import ru.max.botapi.client.queries.DeleteChatQuery;
import ru.max.botapi.client.queries.DeleteCommentQuery;
import ru.max.botapi.client.queries.DeleteMessageQuery;
import ru.max.botapi.client.queries.DeleteScheduledMessageQuery;
import ru.max.botapi.client.queries.EditChatQuery;
import ru.max.botapi.client.queries.EditCommentQuery;
import ru.max.botapi.client.queries.EditMessageQuery;
import ru.max.botapi.client.queries.EditMyCommandsQuery;
import ru.max.botapi.client.queries.EditMyInfoQuery;
import ru.max.botapi.client.queries.EditScheduledMessageQuery;
import ru.max.botapi.client.queries.GetAdminsQuery;
import ru.max.botapi.client.queries.GetChatByLinkQuery;
import ru.max.botapi.client.queries.GetChatQuery;
import ru.max.botapi.client.queries.GetCommentByIdQuery;
import ru.max.botapi.client.queries.GetCommentsQuery;
import ru.max.botapi.client.queries.GetMembersQuery;
import ru.max.botapi.client.queries.GetMembershipQuery;
import ru.max.botapi.client.queries.GetMessageByIdQuery;
import ru.max.botapi.client.queries.GetMessagesQuery;
import ru.max.botapi.client.queries.GetMyInfoQuery;
import ru.max.botapi.client.queries.GetPinnedMessageQuery;
import ru.max.botapi.client.queries.GetScheduledMessageByIdQuery;
import ru.max.botapi.client.queries.GetScheduledMessagesQuery;
import ru.max.botapi.client.queries.GetSubscriptionsQuery;
import ru.max.botapi.client.queries.GetUpdatesQuery;
import ru.max.botapi.client.queries.GetUploadUrlQuery;
import ru.max.botapi.client.queries.GetVideoDetailsQuery;
import ru.max.botapi.client.queries.LeaveChatQuery;
import ru.max.botapi.client.queries.PinMessageQuery;
import ru.max.botapi.client.queries.PostAdminsQuery;
import ru.max.botapi.client.queries.RemoveMemberQuery;
import ru.max.botapi.client.queries.SendActionQuery;
import ru.max.botapi.client.queries.SendCommentQuery;
import ru.max.botapi.client.queries.SendMessageQuery;
import ru.max.botapi.client.queries.SendScheduledMessageQuery;
import ru.max.botapi.client.queries.SubscribeQuery;
import ru.max.botapi.client.queries.UnpinMessageQuery;
import ru.max.botapi.client.queries.UnsubscribeQuery;
import ru.max.botapi.core.MaxSerializer;
import ru.max.botapi.model.ActionRequestBody;
import ru.max.botapi.model.BotCommandsPatch;
import ru.max.botapi.model.BotPatch;
import ru.max.botapi.model.CallbackAnswer;
import ru.max.botapi.model.ChatAdminsList;
import ru.max.botapi.model.ChatPatch;
import ru.max.botapi.model.NewCommentBody;
import ru.max.botapi.model.NewMessageBody;
import ru.max.botapi.model.NewScheduledMessageBody;
import ru.max.botapi.model.PinMessageBody;
import ru.max.botapi.model.SubscriptionRequestBody;
import ru.max.botapi.model.UploadType;

/**
 * High-level facade for the MAX Bot API.
 *
 * <p>Provides factory methods for all supported API endpoints as query builder objects.
 * Use {@link #create(String)} to create an instance with default configuration, or
 * {@link #create(String, MaxClientConfig)} for custom settings.</p>
 *
 * <p>Example usage:</p>
 * <pre>{@code
 * MaxBotAPI api = MaxBotAPI.create("my-access-token");
 * BotInfo info = api.getMyInfo().execute();
 * }</pre>
 *
 * <p>This class implements {@link AutoCloseable} to allow use in try-with-resources blocks,
 * which will shut down the underlying HTTP transport.</p>
 */
public class MaxBotAPI implements AutoCloseable {

    private final MaxClient client;
    private final MaxTransportClient transport;

    /**
     * Creates a {@code MaxBotAPI} wrapping an existing {@link MaxClient}.
     *
     * <p>Use this constructor when you need full control over transport and serializer
     * configuration. {@link #config()} returns the configuration the client was created
     * with.</p>
     *
     * @param client the configured MAX client; must not be {@code null}
     */
    public MaxBotAPI(MaxClient client) {
        this(client, null);
    }

    /**
     * Creates a {@code MaxBotAPI} with an internal client and transport (used by factory methods).
     *
     * @param client    the configured MAX client; must not be {@code null}
     * @param transport the transport to close when this instance is closed; may be {@code null}
     */
    private MaxBotAPI(MaxClient client, MaxTransportClient transport) {
        this.client = Objects.requireNonNull(client, "client must not be null");
        this.transport = transport;
    }

    /**
     * Returns the configuration used to create this instance.
     *
     * @return the client configuration; never {@code null}
     */
    public MaxClientConfig config() {
        return client.config();
    }

    /**
     * Creates a {@code MaxBotAPI} with default configuration.
     *
     * <p>Internally creates a {@link JdkHttpMaxTransportClient} and the serializer of the
     * highest-priority {@link ru.max.botapi.core.MaxSerializerProvider} on the classpath:
     * {@code max-bot-api-jackson} if present, otherwise {@code max-bot-api-gson}.</p>
     *
     * @param accessToken the bot access token; must not be {@code null}
     * @return a new MaxBotAPI instance
     * @throws MaxClientException if no serializer is on the classpath or it cannot be created
     */
    public static MaxBotAPI create(String accessToken) {
        return create(accessToken, MaxClientConfig.defaults());
    }

    /**
     * Creates a {@code MaxBotAPI} with the given configuration.
     *
     * <p>Internally creates a {@link JdkHttpMaxTransportClient} and the serializer of the
     * highest-priority {@link ru.max.botapi.core.MaxSerializerProvider} on the classpath:
     * {@code max-bot-api-jackson} if present, otherwise {@code max-bot-api-gson}.</p>
     *
     * @param accessToken the bot access token; must not be {@code null}
     * @param config      the client configuration; must not be {@code null}
     * @return a new MaxBotAPI instance
     * @throws MaxClientException if no serializer is on the classpath or it cannot be created
     */
    public static MaxBotAPI create(String accessToken, MaxClientConfig config) {
        Objects.requireNonNull(accessToken, "accessToken must not be null");
        Objects.requireNonNull(config, "config must not be null");
        MaxSerializer serializer = DefaultSerializers.load();
        JdkHttpMaxTransportClient transport = new JdkHttpMaxTransportClient(accessToken, config);
        MaxClient client = new MaxClient(transport, serializer, config);
        return new MaxBotAPI(client, transport);
    }

    // ===== Bot Methods =====

    /**
     * Returns a query for {@code GET /me} that retrieves the bot's profile information.
     *
     * @return a {@link GetMyInfoQuery}
     */
    public GetMyInfoQuery getMyInfo() {
        return new GetMyInfoQuery(client);
    }

    /**
     * Returns a query for {@code PATCH /me} that updates the bot's profile information.
     *
     * @param botPatch the patch with fields to update; must not be {@code null}
     * @return an {@link EditMyInfoQuery}
     *
     * @deprecated {@code PATCH /me} is not part of the MAX API documentation. Use
     *             {@link #editMyCommands(BotCommandsPatch)} to manage the bot's commands.
     */
    @Deprecated
    public EditMyInfoQuery editMyInfo(BotPatch botPatch) {
        return new EditMyInfoQuery(client, botPatch);
    }

    /**
     * Returns a query for {@code PATCH /me/commands} that sets the bot's commands.
     *
     * <p>The list replaces the previous one wholesale, so passing an empty list removes every
     * command. At most 32 are accepted.</p>
     *
     * @param patch the commands to set; must not be {@code null}
     * @return an {@link EditMyCommandsQuery}
     */
    public EditMyCommandsQuery editMyCommands(BotCommandsPatch patch) {
        return new EditMyCommandsQuery(client, patch);
    }

    // ===== Chat Methods =====

    /**
     * Returns a query for {@code GET /chats/{chatId}} that retrieves a specific chat.
     *
     * @param chatId the chat identifier
     * @return a {@link GetChatQuery}
     */
    public GetChatQuery getChat(long chatId) {
        return new GetChatQuery(client, chatId);
    }

    /**
     * Returns a query for {@code GET /chats/{chatLink}} that retrieves a chat by its public link.
     *
     * @param chatLink the public chat link or username; must not be {@code null}
     * @return a {@link GetChatByLinkQuery}
     *
     * @deprecated {@code GET /chats/{chatLink}} is not part of the MAX API documentation and
     *             may stop working without notice.
     */
    @Deprecated
    public GetChatByLinkQuery getChatByLink(String chatLink) {
        return new GetChatByLinkQuery(client, chatLink);
    }

    /**
     * Returns a query for {@code PATCH /chats/{chatId}} that edits chat properties.
     *
     * @param chatPatch the patch with fields to update; must not be {@code null}
     * @param chatId    the chat identifier
     * @return an {@link EditChatQuery}
     */
    public EditChatQuery editChat(ChatPatch chatPatch, long chatId) {
        return new EditChatQuery(client, chatPatch, chatId);
    }

    /**
     * Returns a query for {@code DELETE /chats/{chatId}} that deletes a chat.
     *
     * @param chatId the chat identifier
     * @return a {@link DeleteChatQuery}
     *
     * @deprecated {@code DELETE /chats/{chatId}} is not part of the MAX API documentation, and
     *             MAX rejects the call for a bot.
     */
    @Deprecated
    public DeleteChatQuery deleteChat(long chatId) {
        return new DeleteChatQuery(client, chatId);
    }

    /**
     * Returns a query for {@code POST /chats/{chatId}/actions} that sends a typing or other
     * action indicator.
     *
     * @param body   the action request body; must not be {@code null}
     * @param chatId the chat identifier
     * @return a {@link SendActionQuery}
     */
    public SendActionQuery sendAction(ActionRequestBody body, long chatId) {
        return new SendActionQuery(client, body, chatId);
    }

    // ===== Chat Members =====

    /**
     * Returns a query for {@code GET /chats/{chatId}/members} that retrieves the chat member list.
     *
     * @param chatId the chat identifier
     * @return a {@link GetMembersQuery}
     */
    public GetMembersQuery getMembers(long chatId) {
        return new GetMembersQuery(client, chatId);
    }

    /**
     * Returns a query for {@code DELETE /chats/{chatId}/members} that removes a member from
     * a chat.
     *
     * <p>Both {@code chatId} and {@code userId} are required by the MAX API. Use the returned
     * query's {@link RemoveMemberQuery#block(boolean)} to optionally block the user.</p>
     *
     * @param chatId the chat identifier
     * @param userId the user identifier of the member to remove
     * @return a {@link RemoveMemberQuery}
     */
    public RemoveMemberQuery removeMember(long chatId, long userId) {
        return new RemoveMemberQuery(client, chatId, userId);
    }

    /**
     * Returns a query for {@code GET /chats/{chatId}/members/me} that retrieves the bot's
     * own membership info.
     *
     * @param chatId the chat identifier
     * @return a {@link GetMembershipQuery}
     */
    public GetMembershipQuery getMembership(long chatId) {
        return new GetMembershipQuery(client, chatId);
    }

    /**
     * Returns a query for {@code DELETE /chats/{chatId}/members/me} that removes the bot
     * from a chat.
     *
     * @param chatId the chat identifier
     * @return a {@link LeaveChatQuery}
     */
    public LeaveChatQuery leaveChat(long chatId) {
        return new LeaveChatQuery(client, chatId);
    }

    /**
     * Returns a query for {@code GET /chats/{chatId}/members/admins} that retrieves the admin list.
     *
     * @param chatId the chat identifier
     * @return a {@link GetAdminsQuery}
     */
    public GetAdminsQuery getAdmins(long chatId) {
        return new GetAdminsQuery(client, chatId);
    }

    /**
     * Returns a query for {@code POST /chats/{chatId}/members/admins} that promotes members
     * to admin.
     *
     * @param adminsList the list of admins to promote; must not be {@code null}
     * @param chatId     the chat identifier
     * @return a {@link PostAdminsQuery}
     */
    public PostAdminsQuery postAdmins(ChatAdminsList adminsList, long chatId) {
        return new PostAdminsQuery(client, adminsList, chatId);
    }

    /**
     * Returns a query for {@code DELETE /chats/{chatId}/members/admins/{userId}} that demotes
     * an admin.
     *
     * @param chatId the chat identifier
     * @param userId the user identifier of the admin to demote
     * @return a {@link DeleteAdminsQuery}
     */
    public DeleteAdminsQuery deleteAdmins(long chatId, long userId) {
        return new DeleteAdminsQuery(client, chatId, userId);
    }

    // ===== Pin =====

    /**
     * Returns a query for {@code GET /chats/{chatId}/pin} that retrieves the pinned message.
     *
     * @param chatId the chat identifier
     * @return a {@link GetPinnedMessageQuery}
     */
    public GetPinnedMessageQuery getPinnedMessage(long chatId) {
        return new GetPinnedMessageQuery(client, chatId);
    }

    /**
     * Returns a query for {@code PUT /chats/{chatId}/pin} that pins a message in a chat.
     *
     * @param body   the pin message body; must not be {@code null}
     * @param chatId the chat identifier
     * @return a {@link PinMessageQuery}
     */
    public PinMessageQuery pinMessage(PinMessageBody body, long chatId) {
        return new PinMessageQuery(client, body, chatId);
    }

    /**
     * Returns a query for {@code DELETE /chats/{chatId}/pin} that unpins the current message.
     *
     * @param chatId the chat identifier
     * @return an {@link UnpinMessageQuery}
     */
    public UnpinMessageQuery unpinMessage(long chatId) {
        return new UnpinMessageQuery(client, chatId);
    }

    // ===== Messages =====

    /**
     * Returns a query for {@code GET /messages} that retrieves messages with optional filters.
     *
     * @return a {@link GetMessagesQuery}
     */
    public GetMessagesQuery getMessages() {
        return new GetMessagesQuery(client);
    }

    /**
     * Returns a query for {@code GET /messages/{messageId}} that retrieves a specific message.
     *
     * @param messageId the message identifier; must not be {@code null}
     * @return a {@link GetMessageByIdQuery}
     */
    public GetMessageByIdQuery getMessageById(String messageId) {
        return new GetMessageByIdQuery(client, messageId);
    }

    /**
     * Returns a query for {@code POST /messages} that sends a message.
     *
     * <p>Use the returned query's {@code .chatId(long)} or {@code .userId(long)} to specify
     * the recipient.</p>
     *
     * @param body the message body; must not be {@code null}
     * @return a {@link SendMessageQuery}
     */
    public SendMessageQuery sendMessage(NewMessageBody body) {
        return new SendMessageQuery(client, body);
    }

    /**
     * Returns a query for {@code PUT /messages} that edits an existing message.
     *
     * <p>Ordinary messages, with or without attachments, can be edited for seven days
     * from the time they were sent.</p>
     *
     * @param body      the updated message body; must not be {@code null}
     * @param messageId the ID of the message to edit; must not be {@code null}
     * @return an {@link EditMessageQuery}
     */
    public EditMessageQuery editMessage(NewMessageBody body, String messageId) {
        return new EditMessageQuery(client, body, messageId);
    }

    /**
     * Returns a query for {@code DELETE /messages} that deletes a message.
     *
     * @param messageId the ID of the message to delete; must not be {@code null}
     * @return a {@link DeleteMessageQuery}
     */
    public DeleteMessageQuery deleteMessage(String messageId) {
        return new DeleteMessageQuery(client, messageId);
    }

    // ===== Scheduled messages =====

    /**
     * Retrieves scheduled messages by chat or by message identifiers.
     *
     * @return a {@link GetScheduledMessagesQuery}
     */
    public GetScheduledMessagesQuery getScheduledMessages() {
        return new GetScheduledMessagesQuery(client);
    }

    /**
     * Retrieves one scheduled message.
     *
     * @param messageId the message identifier
     * @return a {@link GetScheduledMessageByIdQuery}
     */
    public GetScheduledMessageByIdQuery getScheduledMessageById(String messageId) {
        return new GetScheduledMessageByIdQuery(client, messageId);
    }

    /**
     * Schedules delivery of a message to a chat or user.
     *
     * @param body the message and its scheduled delivery time in epoch milliseconds
     * @return a {@link SendScheduledMessageQuery}
     */
    public SendScheduledMessageQuery sendScheduledMessage(NewScheduledMessageBody body) {
        return new SendScheduledMessageQuery(client, body);
    }

    /**
     * Edits or reschedules a message. Rescheduling can change the message identifier.
     *
     * @param body      the updated message and its scheduled delivery time
     * @param messageId the current message identifier
     * @return an {@link EditScheduledMessageQuery}
     */
    public EditScheduledMessageQuery editScheduledMessage(NewScheduledMessageBody body, String messageId) {
        return new EditScheduledMessageQuery(client, body, messageId);
    }

    /**
     * Cancels a scheduled message.
     *
     * @param messageId the message identifier
     * @return a {@link DeleteScheduledMessageQuery}
     */
    public DeleteScheduledMessageQuery deleteScheduledMessage(String messageId) {
        return new DeleteScheduledMessageQuery(client, messageId);
    }

    // ===== Comments =====

    /**
     * Returns a query for {@code GET /messages/{messageId}/comments} that retrieves the
     * comments on a channel post.
     *
     * @param messageId the post identifier (mid); must not be {@code null}
     * @return a {@link GetCommentsQuery}
     */
    public GetCommentsQuery getComments(String messageId) {
        return new GetCommentsQuery(client, messageId);
    }

    /**
     * Returns a query for {@code GET /messages/{messageId}/comments/{commentId}} that retrieves
     * one comment by its identifier.
     *
     * @param messageId the post identifier (mid); must not be {@code null}
     * @param commentId the comment identifier (mid); must not be {@code null}
     * @return a {@link GetCommentByIdQuery}
     */
    public GetCommentByIdQuery getCommentById(String messageId, String commentId) {
        return new GetCommentByIdQuery(client, messageId, commentId);
    }

    /**
     * Returns a query for {@code POST /messages/{messageId}/comments} that posts a comment on a
     * channel post.
     *
     * @param body      the comment to post; must not be {@code null}
     * @param messageId the post identifier (mid); must not be {@code null}
     * @return a {@link SendCommentQuery}
     */
    public SendCommentQuery sendComment(NewCommentBody body, String messageId) {
        return new SendCommentQuery(client, body, messageId);
    }

    /**
     * Returns a query for {@code PUT /messages/{messageId}/comments} that edits a comment.
     *
     * @param body      the updated comment; must not be {@code null}
     * @param messageId the post identifier (mid); must not be {@code null}
     * @param commentId the identifier of the comment to edit; must not be {@code null}
     * @return an {@link EditCommentQuery}
     */
    public EditCommentQuery editComment(NewCommentBody body, String messageId, String commentId) {
        return new EditCommentQuery(client, body, messageId, commentId);
    }

    /**
     * Returns a query for {@code DELETE /messages/{messageId}/comments} that deletes a comment.
     *
     * <p>A deleted comment cannot be restored.</p>
     *
     * @param messageId the post identifier (mid); must not be {@code null}
     * @param commentId the identifier of the comment to delete; must not be {@code null}
     * @return a {@link DeleteCommentQuery}
     */
    public DeleteCommentQuery deleteComment(String messageId, String commentId) {
        return new DeleteCommentQuery(client, messageId, commentId);
    }

    // ===== Callback =====

    /**
     * Returns a query for {@code POST /answers} that answers a callback from an inline button.
     *
     * <p>{@code callbackId} is required by the MAX API. It identifies the callback interaction
     * to acknowledge.</p>
     *
     * @param answer     the callback answer; must not be {@code null}
     * @param callbackId the ID of the callback to answer; must not be {@code null}
     * @return an {@link AnswerOnCallbackQuery}
     */
    public AnswerOnCallbackQuery answerOnCallback(CallbackAnswer answer, String callbackId) {
        return new AnswerOnCallbackQuery(client, answer, callbackId);
    }

    // ===== Subscriptions =====

    /**
     * Returns a query for {@code GET /subscriptions} that lists active webhook subscriptions.
     *
     * @return a {@link GetSubscriptionsQuery}
     */
    public GetSubscriptionsQuery getSubscriptions() {
        return new GetSubscriptionsQuery(client);
    }

    /**
     * Returns a query for {@code POST /subscriptions} that registers a webhook URL.
     *
     * @param body the subscription request body; must not be {@code null}
     * @return a {@link SubscribeQuery}
     */
    public SubscribeQuery subscribe(SubscriptionRequestBody body) {
        return new SubscribeQuery(client, body);
    }

    /**
     * Returns a query for {@code DELETE /subscriptions} that removes a webhook subscription.
     *
     * @param url the webhook URL to unsubscribe; must not be {@code null}
     * @return an {@link UnsubscribeQuery}
     */
    public UnsubscribeQuery unsubscribe(String url) {
        return new UnsubscribeQuery(client, url);
    }

    // ===== Updates (Long Polling) =====

    /**
     * Returns a query for {@code GET /updates} that long-polls for incoming updates.
     *
     * @return a {@link GetUpdatesQuery}
     */
    public GetUpdatesQuery getUpdates() {
        return new GetUpdatesQuery(client);
    }

    // ===== Uploads =====

    /**
     * Returns a query for {@code POST /uploads} that requests an upload URL for a file.
     *
     * @param type the upload type (image, video, audio, or file); must not be {@code null}
     * @return a {@link GetUploadUrlQuery}
     */
    public GetUploadUrlQuery getUploadUrl(UploadType type) {
        return new GetUploadUrlQuery(client, type);
    }

    /**
     * Creates a {@link MaxUploadAPI} with this API's serializer and configuration (connect
     * timeout and SSL context).
     *
     * <p>The caller owns the returned instance and closes it.</p>
     *
     * @return a new upload API
     */
    public MaxUploadAPI uploads() {
        return new MaxUploadAPI(client.serializer(), client.config());
    }

    // ===== Video =====

    /**
     * Returns a query for {@code GET /videos/{videoToken}} that retrieves video attachment details.
     *
     * @param videoToken the video token; must not be {@code null}
     * @return a {@link GetVideoDetailsQuery}
     */
    public GetVideoDetailsQuery getVideoAttachmentDetails(String videoToken) {
        return new GetVideoDetailsQuery(client, videoToken);
    }

    /**
     * Returns the JSON serializer used by the underlying client.
     *
     * <p>This is the same serializer instance used for request/response
     * serialization. Useful for webhook update deserialization.</p>
     *
     * @return the serializer; never {@code null}
     */
    public MaxSerializer serializer() {
        return client.serializer();
    }

    /**
     * Returns the underlying {@link MaxClient} for advanced use cases.
     *
     * @return the MAX client
     */
    public MaxClient client() {
        return client;
    }

    /**
     * Closes the underlying HTTP transport, releasing all resources.
     *
     * <p>After calling this method, any queries obtained from this instance will fail.</p>
     */
    @Override
    public void close() {
        if (transport != null) {
            transport.close();
        }
    }
}
