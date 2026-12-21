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

import java.io.File;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import ru.max.botapi.core.MaxSerializer;
import ru.max.botapi.model.FileUploadedInfo;
import ru.max.botapi.model.ImageUploadedInfo;
import ru.max.botapi.model.MediaUploadedInfo;
import ru.max.botapi.model.UploadEndpoint;
import ru.max.botapi.model.UploadType;

/**
 * Provides file upload functionality to MAX platform upload endpoints.
 *
 * <p>The MAX upload flow is two-step: first call
 * {@link MaxBotAPI#getUploadUrl(ru.max.botapi.model.UploadType)} to obtain an
 * {@link UploadEndpoint}, then transfer the bytes to {@code endpoint.url()}. The shape of
 * the upload response and the moment when the attachment token becomes available depend
 * on the upload type:</p>
 *
 * <ul>
 *   <li>{@code FILE} — JSON response carries {@code fileId} and {@code token}. Use
 *       {@link #uploadFile(UploadEndpoint, Path, String)} or one of its overloads.</li>
 *   <li>{@code IMAGE} — JSON response carries a {@code photos} map of token references.
 *       Use {@link #uploadImage(UploadEndpoint, Path, String)} or one of its overloads.</li>
 *   <li>{@code VIDEO} / {@code AUDIO} — XML response ({@code <retval>1</retval>}) carries
 *       no token; the attachment token must come from {@link UploadEndpoint#token()}.
 *       Use {@link #uploadMedia(UploadEndpoint, Path, String)} or one of its overloads.</li>
 * </ul>
 *
 * <p>Uploads check the payload size and original filename (including its extension) against
 * {@link MaxClientConfig#uploadLimits()} before sending a request. An exceeded limit causes
 * {@link IllegalArgumentException}. The client does not decode media. To check known metadata
 * directly, use {@link UploadLimits#validateImageDimensions(int, int)} or
 * {@link UploadLimits#validateAudioDuration(Duration)}.</p>
 *
 * <p>For audio and video, pass the same {@link UploadType} used to obtain the endpoint.
 * Overloads without a type apply the larger of the audio and video limits, or no size limit
 * when either is disabled.</p>
 *
 * <p>File-based uploads stream the file content directly from disk using
 * {@link HttpRequest.BodyPublishers#ofFile(Path)} without loading the entire file into
 * heap memory. This avoids {@code OutOfMemoryError} for large files such as videos.</p>
 *
 * <p>Connections use the connect timeout and SSL context of the {@link MaxClientConfig} given
 * to the constructor (the defaults otherwise), and each upload is limited to
 * {@link #DEFAULT_UPLOAD_TIMEOUT} unless another timeout is given. {@link MaxBotAPI#uploads()}
 * creates an instance configured like the API client.</p>
 *
 * <p>This class implements {@link AutoCloseable}; calling {@link #close()} shuts down the
 * HTTP client and the internal executor service.</p>
 *
 * <p>Example usage:</p>
 * <pre>{@code
 * MaxBotAPI api = MaxBotAPI.create("my-token");
 * try (MaxUploadAPI uploadApi = api.uploads()) {
 *     UploadEndpoint endpoint = api.getUploadUrl(UploadType.IMAGE).execute();
 *     ImageUploadedInfo info = uploadApi.uploadImage(endpoint, Path.of("photo.jpg"), "photo.jpg");
 *
 *     ImageAttachmentRequest att = new ImageAttachmentRequest(
 *         new PhotoAttachmentRequestPayload(null, null, info.photos()));
 *     api.sendMessage(new NewMessageBody("look", List.of(att), null, null, null))
 *         .chatId(chatId).execute();
 * }
 * }</pre>
 */
public class MaxUploadAPI implements AutoCloseable {

    /** Default limit for a single upload, from sending the request to reading the response. */
    public static final Duration DEFAULT_UPLOAD_TIMEOUT = Duration.ofMinutes(10);

    private static final String MULTIPART_BOUNDARY_PREFIX = "----MaxBotApi";
    private static final String CRLF = "\r\n";

    /** Matches the integer body of {@code <retval>...</retval>} responses (video/audio). */
    private static final Pattern RETVAL_PATTERN =
            Pattern.compile("<retval>\\s*(-?\\d+)\\s*</retval>");

    private final ExecutorService executorService;
    private final HttpClient httpClient;
    private final MaxSerializer serializer;
    private final Duration uploadTimeout;
    private final UploadLimits limits;

    /**
     * Creates a {@code MaxUploadAPI} using the serializer of the highest-priority
     * {@link ru.max.botapi.core.MaxSerializerProvider} on the classpath.
     *
     * <p>Requires {@code max-bot-api-jackson} or {@code max-bot-api-gson} on the classpath;
     * Jackson is preferred when both are present.</p>
     *
     * @throws MaxClientException if no serializer is on the classpath or it cannot be created
     */
    public MaxUploadAPI() {
        this(DefaultSerializers.load());
    }

    /**
     * Creates a {@code MaxUploadAPI} with an explicit serializer.
     *
     * @param serializer the JSON serializer for deserializing JSON upload responses
     *                   (file/image); must not be {@code null}
     */
    public MaxUploadAPI(MaxSerializer serializer) {
        this(serializer, MaxClientConfig.defaults());
    }

    /**
     * Creates a {@code MaxUploadAPI} that connects with the given configuration's connect timeout
     * and SSL context and limits each upload to {@link #DEFAULT_UPLOAD_TIMEOUT}.
     *
     * @param serializer the JSON serializer for upload responses; must not be {@code null}
     * @param config     the client configuration; must not be {@code null}
     */
    public MaxUploadAPI(MaxSerializer serializer, MaxClientConfig config) {
        this(serializer, config, DEFAULT_UPLOAD_TIMEOUT);
    }

    /**
     * Creates a {@code MaxUploadAPI} with an explicit limit for each upload.
     *
     * @param serializer    the JSON serializer for upload responses; must not be {@code null}
     * @param config        the client configuration; must not be {@code null}
     * @param uploadTimeout the limit for a single upload; must be positive. Large videos on a
     *                      slow link need a generous value
     * @throws IllegalArgumentException if {@code uploadTimeout} is not positive
     */
    public MaxUploadAPI(MaxSerializer serializer, MaxClientConfig config, Duration uploadTimeout) {
        this.serializer = Objects.requireNonNull(serializer, "serializer must not be null");
        Objects.requireNonNull(config, "config must not be null");
        this.limits = config.uploadLimits();
        this.uploadTimeout = Objects.requireNonNull(uploadTimeout, "uploadTimeout must not be null");
        if (uploadTimeout.isNegative() || uploadTimeout.isZero()) {
            throw new IllegalArgumentException("uploadTimeout must be positive, got: " + uploadTimeout);
        }
        this.executorService = Executors.newVirtualThreadPerTaskExecutor();
        HttpClient.Builder builder = HttpClient.newBuilder()
                .executor(executorService)
                .connectTimeout(config.connectTimeout())
                .followRedirects(HttpClient.Redirect.NORMAL);
        if (config.sslContext() != null) {
            builder.sslContext(config.sslContext());
        }
        this.httpClient = builder.build();
    }

    // ===== FILE =====

    /**
     * Uploads a file at the given {@link Path} to the {@code FILE} upload endpoint.
     *
     * @param endpoint the endpoint returned by {@code getUploadUrl(UploadType.FILE)};
     *                 must not be {@code null}
     * @param filePath the path of the file to upload; must not be {@code null}
     * @param filename the filename to advertise in the multipart Content-Disposition;
     *                 must not be {@code null}
     * @return the parsed JSON response containing {@code fileId} and {@code token}
     * @throws IllegalArgumentException if a configured upload limit is exceeded
     * @throws MaxClientException if an I/O error occurs or the server returns a non-2xx status
     */
    public FileUploadedInfo uploadFile(UploadEndpoint endpoint, Path filePath, String filename) {
        Objects.requireNonNull(endpoint, "endpoint must not be null");
        String body = transfer(endpoint.url(), limits.maxFileBytes(), ofFileSafe(filePath), filename);
        return serializer.deserialize(body, FileUploadedInfo.class);
    }

    /**
     * Convenience overload accepting a {@link File} (delegates to the {@link Path} form).
     *
     * @param endpoint the upload endpoint; must not be {@code null}
     * @param file     the file to upload; must not be {@code null}
     * @return the parsed JSON response
     * @throws IllegalArgumentException if a configured upload limit is exceeded
     * @throws MaxClientException if an I/O error occurs
     */
    public FileUploadedInfo uploadFile(UploadEndpoint endpoint, File file) {
        Objects.requireNonNull(file, "file must not be null");
        return uploadFile(endpoint, file.toPath(), file.getName());
    }

    /**
     * Uploads in-memory data to the {@code FILE} upload endpoint.
     *
     * <p>Prefer the {@link Path} overload for large files to avoid heap exhaustion.</p>
     *
     * @param endpoint the upload endpoint; must not be {@code null}
     * @param data     the file bytes; must not be {@code null}
     * @param filename the filename to advertise in the multipart form; must not be {@code null}
     * @return the parsed JSON response
     * @throws IllegalArgumentException if a configured upload limit is exceeded
     * @throws MaxClientException if an I/O error occurs
     */
    public FileUploadedInfo uploadFile(UploadEndpoint endpoint, byte[] data, String filename) {
        Objects.requireNonNull(endpoint, "endpoint must not be null");
        String body = transfer(endpoint.url(), limits.maxFileBytes(), ofBytes(data), filename);
        return serializer.deserialize(body, FileUploadedInfo.class);
    }

    // ===== IMAGE =====

    /**
     * Uploads a file at the given {@link Path} to the {@code IMAGE} upload endpoint.
     *
     * @param endpoint the endpoint returned by {@code getUploadUrl(UploadType.IMAGE)};
     *                 must not be {@code null}
     * @param filePath the path of the file to upload; must not be {@code null}
     * @param filename the filename to advertise; must not be {@code null}
     * @return the parsed JSON response containing the {@code photos} map
     * @throws IllegalArgumentException if a configured upload limit is exceeded
     * @throws MaxClientException if an I/O error occurs or the server returns a non-2xx status
     */
    public ImageUploadedInfo uploadImage(UploadEndpoint endpoint, Path filePath, String filename) {
        Objects.requireNonNull(endpoint, "endpoint must not be null");
        String body = transfer(endpoint.url(), limits.maxImageBytes(), ofFileSafe(filePath), filename);
        return serializer.deserialize(body, ImageUploadedInfo.class);
    }

    /**
     * Convenience overload accepting a {@link File} (delegates to the {@link Path} form).
     *
     * @param endpoint the upload endpoint; must not be {@code null}
     * @param file     the file to upload; must not be {@code null}
     * @return the parsed JSON response
     * @throws IllegalArgumentException if a configured upload limit is exceeded
     * @throws MaxClientException if an I/O error occurs
     */
    public ImageUploadedInfo uploadImage(UploadEndpoint endpoint, File file) {
        Objects.requireNonNull(file, "file must not be null");
        return uploadImage(endpoint, file.toPath(), file.getName());
    }

    /**
     * Uploads in-memory data to the {@code IMAGE} upload endpoint.
     *
     * @param endpoint the upload endpoint; must not be {@code null}
     * @param data     the image bytes; must not be {@code null}
     * @param filename the filename to advertise; must not be {@code null}
     * @return the parsed JSON response
     * @throws IllegalArgumentException if a configured upload limit is exceeded
     * @throws MaxClientException if an I/O error occurs
     */
    public ImageUploadedInfo uploadImage(UploadEndpoint endpoint, byte[] data, String filename) {
        Objects.requireNonNull(endpoint, "endpoint must not be null");
        String body = transfer(endpoint.url(), limits.maxImageBytes(), ofBytes(data), filename);
        return serializer.deserialize(body, ImageUploadedInfo.class);
    }

    // ===== VIDEO / AUDIO =====

    /**
     * Uploads a file from disk using the size limit for the specified media type.
     *
     * @param endpoint the audio or video endpoint with a pre-assigned attachment token
     * @param type {@link UploadType#AUDIO} or {@link UploadType#VIDEO}, as used to obtain the endpoint
     * @param filePath the file to upload
     * @param filename the filename to advertise
     * @return the endpoint token and the parsed XML retval
     * @throws IllegalArgumentException if the type is invalid, the token is missing or a limit is exceeded
     * @throws MaxClientException on upload failure or an invalid response
     */
    public MediaUploadedInfo uploadMedia(UploadEndpoint endpoint, UploadType type, Path filePath, String filename) {
        String body = transfer(mediaUrl(endpoint), limits.maxMediaBytes(type), ofFileSafe(filePath), filename);
        return new MediaUploadedInfo(endpoint.token(), parseRetval(body));
    }

    /**
     * Uploads a file using the size limit for the specified media type.
     *
     * @param endpoint the audio or video endpoint with a pre-assigned attachment token
     * @param type {@link UploadType#AUDIO} or {@link UploadType#VIDEO}, as used to obtain the endpoint
     * @param file the file to upload under its own name
     * @return the endpoint token and the parsed XML retval
     * @throws IllegalArgumentException if the type is invalid, the token is missing or a limit is exceeded
     * @throws MaxClientException on upload failure or an invalid response
     */
    public MediaUploadedInfo uploadMedia(UploadEndpoint endpoint, UploadType type, File file) {
        Objects.requireNonNull(file, "file must not be null");
        return uploadMedia(endpoint, type, file.toPath(), file.getName());
    }

    /**
     * Uploads in-memory data using the size limit for the specified media type.
     *
     * @param endpoint the audio or video endpoint with a pre-assigned attachment token
     * @param type {@link UploadType#AUDIO} or {@link UploadType#VIDEO}, as used to obtain the endpoint
     * @param data the media bytes
     * @param filename the filename to advertise
     * @return the endpoint token and the parsed XML retval
     * @throws IllegalArgumentException if the type is invalid, the token is missing or a limit is exceeded
     * @throws MaxClientException on upload failure or an invalid response
     */
    public MediaUploadedInfo uploadMedia(UploadEndpoint endpoint, UploadType type, byte[] data, String filename) {
        String body = transfer(mediaUrl(endpoint), limits.maxMediaBytes(type), ofBytes(data), filename);
        return new MediaUploadedInfo(endpoint.token(), parseRetval(body));
    }

    /**
     * Uploads a file from disk using the larger of the audio and video size limits.
     * If either size limit is disabled, this overload skips the size check.
     *
     * @param endpoint the audio or video endpoint with a pre-assigned attachment token
     * @param filePath the file to upload
     * @param filename the filename to advertise
     * @return the endpoint token and the parsed XML retval
     * @throws IllegalArgumentException if the token is missing or a limit is exceeded
     * @throws MaxClientException on upload failure or an invalid response
     */
    public MediaUploadedInfo uploadMedia(UploadEndpoint endpoint, Path filePath, String filename) {
        String body = transfer(mediaUrl(endpoint), limits.maxMediaBytes(), ofFileSafe(filePath), filename);
        return new MediaUploadedInfo(endpoint.token(), parseRetval(body));
    }

    /**
     * Uploads a file using the larger of the audio and video size limits.
     * If either size limit is disabled, this overload skips the size check.
     *
     * @param endpoint the audio or video endpoint with a pre-assigned attachment token
     * @param file the file to upload under its own name
     * @return the endpoint token and the parsed XML retval
     * @throws IllegalArgumentException if the token is missing or a limit is exceeded
     * @throws MaxClientException on upload failure or an invalid response
     */
    public MediaUploadedInfo uploadMedia(UploadEndpoint endpoint, File file) {
        Objects.requireNonNull(file, "file must not be null");
        return uploadMedia(endpoint, file.toPath(), file.getName());
    }

    /**
     * Uploads in-memory data using the larger of the audio and video size limits.
     * If either size limit is disabled, this overload skips the size check.
     *
     * @param endpoint the audio or video endpoint with a pre-assigned attachment token
     * @param data the media bytes
     * @param filename the filename to advertise
     * @return the endpoint token and the parsed XML retval
     * @throws IllegalArgumentException if the token is missing or a limit is exceeded
     * @throws MaxClientException on upload failure or an invalid response
     */
    public MediaUploadedInfo uploadMedia(UploadEndpoint endpoint, byte[] data, String filename) {
        String body = transfer(mediaUrl(endpoint), limits.maxMediaBytes(), ofBytes(data), filename);
        return new MediaUploadedInfo(endpoint.token(), parseRetval(body));
    }

    /**
     * Shuts down the HTTP client and the internal executor service.
     *
     * <p>Initiates an orderly shutdown and waits up to 5 seconds for any in-flight
     * uploads to complete. If the timeout expires, remaining uploads are aborted.
     * After calling this method the upload API instance must not be used.</p>
     */
    @Override
    public void close() {
        httpClient.shutdown();
        try {
            if (!httpClient.awaitTermination(Duration.ofSeconds(5))) {
                httpClient.shutdownNow();
            }
        } catch (InterruptedException e) {
            httpClient.shutdownNow();
            Thread.currentThread().interrupt();
        }
        executorService.shutdown();
        try {
            if (!executorService.awaitTermination(5, TimeUnit.SECONDS)) {
                executorService.shutdownNow();
            }
        } catch (InterruptedException e) {
            executorService.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    // ===== Internal transport helpers =====

    private static String mediaUrl(UploadEndpoint endpoint) {
        Objects.requireNonNull(endpoint, "endpoint must not be null");
        if (endpoint.token() == null) {
            throw new IllegalArgumentException(
                    "endpoint.token() must not be null for video/audio uploads — "
                    + "the upload response carries no token, the attachment token comes "
                    + "from the UploadEndpoint returned by POST /uploads.");
        }
        return endpoint.url();
    }

    private static HttpRequest.BodyPublisher ofBytes(byte[] data) {
        return HttpRequest.BodyPublishers.ofByteArray(Objects.requireNonNull(data, "data must not be null"));
    }

    private String transfer(String uploadUrl, long maxBytes, HttpRequest.BodyPublisher payload, String filename) {
        limits.validateUpload(filename, payload.contentLength(), maxBytes);

        String boundary = newBoundary();
        byte[] partHeader = buildPartHeader(boundary, filename);
        byte[] footer = (CRLF + "--" + boundary + "--" + CRLF).getBytes(StandardCharsets.UTF_8);

        // Stream the file content without loading it into heap memory.
        // BodyPublishers.concat() (Java 21) sequences publishers without buffering.
        HttpRequest.BodyPublisher bodyPublisher = HttpRequest.BodyPublishers.concat(
                HttpRequest.BodyPublishers.ofByteArray(partHeader),
                payload,
                HttpRequest.BodyPublishers.ofByteArray(footer));

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(uploadUrl))
                .header("Content-Type", "multipart/form-data; boundary=" + boundary)
                .timeout(uploadTimeout)
                .POST(bodyPublisher)
                .build();

        return executeAndReadBody(request);
    }

    /**
     * Sends the request and returns the response body. Throws on non-2xx status.
     *
     * @param request the prepared request
     * @return the response body as a string
     * @throws MaxClientException on non-2xx status, I/O failure, or interruption
     */
    private String executeAndReadBody(HttpRequest request) {
        try {
            HttpResponse<String> response = httpClient.send(request,
                    HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status < 200 || status >= 300) {
                throw new MaxClientException(
                        "Upload failed with HTTP status " + status + ": " + response.body(),
                        new IOException("HTTP " + status));
            }
            return response.body();
        } catch (IOException e) {
            throw new MaxClientException("Upload request failed", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MaxClientException("Upload request interrupted", e);
        }
    }

    /**
     * Parses the {@code <retval>...</retval>} integer from a video/audio upload response body.
     *
     * @param body the response body
     * @return the parsed integer
     * @throws MaxClientException if the body does not contain a parseable retval element
     */
    private static int parseRetval(String body) {
        if (body == null) {
            throw new MaxClientException(
                    "Empty upload response body; expected <retval>N</retval>",
                    new IOException("null body"));
        }
        Matcher m = RETVAL_PATTERN.matcher(body);
        if (!m.find()) {
            throw new MaxClientException(
                    "Unexpected upload response body, no <retval> element found: " + body,
                    new IOException("invalid response"));
        }
        try {
            return Integer.parseInt(m.group(1));
        } catch (NumberFormatException e) {
            throw new MaxClientException(
                    "Unparseable retval value in upload response: " + m.group(1), e);
        }
    }

    private static String newBoundary() {
        return MULTIPART_BOUNDARY_PREFIX + UUID.randomUUID().toString().replace("-", "");
    }

    /**
     * Wraps {@link HttpRequest.BodyPublishers#ofFile(Path)} and re-throws {@link IOException}
     * as {@link MaxClientException}.
     */
    private static HttpRequest.BodyPublisher ofFileSafe(Path filePath) {
        Objects.requireNonNull(filePath, "filePath must not be null");
        try {
            return HttpRequest.BodyPublishers.ofFile(filePath);
        } catch (IOException e) {
            throw new MaxClientException("Cannot open file for upload: " + filePath, e);
        }
    }

    /**
     * Escapes a filename for the quoted {@code filename} parameter the way browsers do
     * (WHATWG HTML multipart encoding): {@code "} becomes {@code %22} and line breaks
     * {@code %0D}/{@code %0A}, so a name cannot end the parameter or inject a header line.
     */
    static String escapeFilename(String filename) {
        return filename.replace("\"", "%22").replace("\r", "%0D").replace("\n", "%0A");
    }

    private static byte[] buildPartHeader(String boundary, String filename) {
        String header = "--" + boundary + CRLF
                + "Content-Disposition: form-data; name=\"file\"; filename=\""
                + escapeFilename(filename) + "\""
                + CRLF
                + "Content-Type: application/octet-stream" + CRLF
                + CRLF;
        return header.getBytes(StandardCharsets.UTF_8);
    }
}
