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
import java.net.http.HttpTimeoutException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;

import com.github.tomakehurst.wiremock.junit5.WireMockRuntimeInfo;
import com.github.tomakehurst.wiremock.junit5.WireMockTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import ru.max.botapi.model.FileUploadedInfo;
import ru.max.botapi.model.ImageUploadedInfo;
import ru.max.botapi.model.MediaUploadedInfo;
import ru.max.botapi.model.UploadEndpoint;
import ru.max.botapi.model.UploadType;
import ru.max.botapi.testsupport.TestSerializers;

import static com.github.tomakehurst.wiremock.client.WireMock.aResponse;
import static com.github.tomakehurst.wiremock.client.WireMock.containing;
import static com.github.tomakehurst.wiremock.client.WireMock.post;
import static com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor;
import static com.github.tomakehurst.wiremock.client.WireMock.stubFor;
import static com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo;
import static com.github.tomakehurst.wiremock.client.WireMock.verify;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for {@link MaxUploadAPI}.
 */
@WireMockTest
class MaxUploadAPITest {

    // ===== FILE =====

    @Test
    void uploadFile_parsesFileIdAndToken(WireMockRuntimeInfo wmInfo) {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"fileId\": 3343344796, \"token\": \"file-tok\"}")));

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", null);
            FileUploadedInfo info = uploadApi.uploadFile(
                    endpoint, "hello".getBytes(), "test.txt");

            assertThat(info.fileId()).isEqualTo(3343344796L);
            assertThat(info.token()).isEqualTo("file-tok");
        }
    }

    @Test
    void uploadFile_streamingPath(WireMockRuntimeInfo wmInfo, @TempDir Path tempDir)
            throws IOException {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"fileId\": 1, \"token\": \"stream-tok\"}")));

        Path testFile = tempDir.resolve("test.txt");
        Files.writeString(testFile, "streaming");

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", null);
            FileUploadedInfo info = uploadApi.uploadFile(endpoint, testFile, "test.txt");
            assertThat(info.token()).isEqualTo("stream-tok");
            assertThat(info.fileId()).isEqualTo(1L);
        }
    }

    @Test
    void uploadFile_fileObject(WireMockRuntimeInfo wmInfo, @TempDir Path tempDir)
            throws IOException {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody("{\"fileId\": 2, \"token\": \"file-obj\"}")));

        Path testFile = tempDir.resolve("file.txt");
        Files.writeString(testFile, "data");
        File file = testFile.toFile();

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", null);
            FileUploadedInfo info = uploadApi.uploadFile(endpoint, file);
            assertThat(info.token()).isEqualTo("file-obj");
        }
    }

    // ===== IMAGE =====

    @Test
    void uploadImage_parsesPhotosMap(WireMockRuntimeInfo wmInfo) {
        String body = "{\"photos\": {\"abc==\": {\"token\": \"photo-tok-1\"}}}";
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(body)));

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", null);
            ImageUploadedInfo info = uploadApi.uploadImage(
                    endpoint, "img".getBytes(), "img.jpg");

            assertThat(info.photos()).hasSize(1);
            assertThat(info.photos().get("abc==").token()).isEqualTo("photo-tok-1");
        }
    }

    @Test
    void uploadImage_multiplePhotos(WireMockRuntimeInfo wmInfo) {
        String body = "{\"photos\": {"
                + "\"k1\": {\"token\": \"t1\"},"
                + "\"k2\": {\"token\": \"t2\"}}}";
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/json")
                        .withBody(body)));

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", null);
            ImageUploadedInfo info = uploadApi.uploadImage(
                    endpoint, "img".getBytes(), "img.jpg");

            assertThat(info.photos()).hasSize(2);
            assertThat(info.photos().get("k1").token()).isEqualTo("t1");
            assertThat(info.photos().get("k2").token()).isEqualTo("t2");
        }
    }

    // ===== VIDEO / AUDIO =====

    @Test
    void uploadMedia_parsesRetvalAndCarriesEndpointToken(WireMockRuntimeInfo wmInfo) {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/xml")
                        .withBody("<?xml version=\"1.0\" encoding=\"UTF-8\" "
                                + "standalone=\"no\"?><retval>1</retval>")));

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", "video-tok-from-endpoint");
            MediaUploadedInfo info = uploadApi.uploadMedia(
                    endpoint, "data".getBytes(), "vid.mp4");

            assertThat(info.token()).isEqualTo("video-tok-from-endpoint");
            assertThat(info.retval()).isEqualTo(1);
        }
    }

    @Test
    void uploadMedia_throwsWhenEndpointTokenIsNull(WireMockRuntimeInfo wmInfo) {
        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", null);

            assertThatThrownBy(() -> uploadApi.uploadMedia(
                    endpoint, "data".getBytes(), "vid.mp4"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("token");
        }
    }

    @Test
    void uploadMedia_streamingPath(WireMockRuntimeInfo wmInfo, @TempDir Path tempDir)
            throws IOException {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/xml")
                        .withBody("<retval>1</retval>")));

        Path testFile = tempDir.resolve("audio.mp3");
        Files.writeString(testFile, "x");

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", "audio-tok");
            MediaUploadedInfo info = uploadApi.uploadMedia(endpoint, testFile, "audio.mp3");
            assertThat(info.token()).isEqualTo("audio-tok");
            assertThat(info.retval()).isEqualTo(1);
        }
    }

    @Test
    void uploadMedia_fileObject(WireMockRuntimeInfo wmInfo, @TempDir Path tempDir)
            throws IOException {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withHeader("Content-Type", "application/xml")
                        .withBody("<retval>1</retval>")));

        Path testFile = tempDir.resolve("vid.mp4");
        Files.writeString(testFile, "x");

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", "vid-tok");
            MediaUploadedInfo info = uploadApi.uploadMedia(endpoint, testFile.toFile());
            assertThat(info.token()).isEqualTo("vid-tok");
        }
    }

    @Test
    void uploadMedia_throwsOnUnparseableBody(WireMockRuntimeInfo wmInfo) {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(200)
                        .withBody("<wrong-element>oops</wrong-element>")));

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", "tok");
            assertThatThrownBy(() -> uploadApi.uploadMedia(
                    endpoint, "data".getBytes(), "vid.mp4"))
                    .isInstanceOf(MaxClientException.class)
                    .hasMessageContaining("retval");
        }
    }

    // ===== Upload limits =====

    @Test
    void clientAppliesTypeSpecificLimitsBeforeSending(WireMockRuntimeInfo wmInfo, @TempDir Path dir)
            throws IOException {
        UploadLimits limits = UploadLimits.builder()
                .maxFileBytes(1).maxImageBytes(2).maxAudioBytes(3).maxVideoBytes(4).build();
        MaxClientConfig config = MaxClientConfig.builder().uploadLimits(limits).build();
        UploadEndpoint endpoint = new UploadEndpoint(wmInfo.getHttpBaseUrl() + "/upload", "token");
        Path path = Files.write(dir.resolve("file"), new byte[5]);

        try (MaxBotAPI api = MaxBotAPI.create("token", config);
                MaxUploadAPI uploads = api.uploads()) {
            assertThatThrownBy(() -> uploads.uploadFile(endpoint, new byte[2], "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 1");
            assertThatThrownBy(() -> uploads.uploadImage(endpoint, new byte[3], "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 2");
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, UploadType.AUDIO, new byte[4], "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 3");
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, UploadType.VIDEO, new byte[5], "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 4");

            assertThatThrownBy(() -> uploads.uploadFile(endpoint, path.toFile()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 1");
            assertThatThrownBy(() -> uploads.uploadImage(endpoint, path.toFile()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 2");
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, UploadType.AUDIO, path.toFile()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 3");
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, UploadType.VIDEO, path, "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 4");
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, path.toFile()))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 4");
        }
        verify(0, postRequestedFor(urlPathEqualTo("/upload")));
    }

    @Test
    void rejectsOversizeSparseFileUsingLongSizeBeforeBuildingRequest(@TempDir Path dir) throws IOException {
        Path path = dir.resolve("large.bin");
        try (FileChannel channel = FileChannel.open(path, StandardOpenOption.WRITE,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.SPARSE)) {
            channel.write(ByteBuffer.wrap(new byte[1]), 4_294_967_296L);
        }
        UploadEndpoint endpoint = new UploadEndpoint("invalid URL", null);
        try (MaxUploadAPI uploads = new MaxUploadAPI(TestSerializers.create())) {
            assertThatThrownBy(() -> uploads.uploadFile(endpoint, path, "large.bin"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("4294967297").hasMessageContaining("4294967296");
        }
    }

    @Test
    void countsRawUnicodeCodePointsIncludingExtensionBeforeEscaping(WireMockRuntimeInfo wmInfo, @TempDir Path dir)
            throws IOException {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse().withBody("{\"fileId\": 1, \"token\": \"t\"}")));
        UploadEndpoint endpoint = new UploadEndpoint(wmInfo.getHttpBaseUrl() + "/upload", "token");
        String name = "x".repeat(192) + "🚀\"\r\n.txt";
        Path path = Files.writeString(dir.resolve("file"), "x");
        try (MaxUploadAPI uploads = new MaxUploadAPI(TestSerializers.create())) {
            uploads.uploadFile(endpoint, new byte[1], name);
            assertThatThrownBy(() -> uploads.uploadImage(endpoint, path, name + "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("201");
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, new byte[1], name + "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("201");
        }
        verify(1, postRequestedFor(urlPathEqualTo("/upload")));
        verify(postRequestedFor(urlPathEqualTo("/upload"))
                .withRequestBody(containing("%22%0D%0A.txt")));
    }

    @Test
    void fileAndImageLimitsExcludeMultipartHeaders(WireMockRuntimeInfo wmInfo, @TempDir Path dir)
            throws IOException {
        stubFor(post(urlPathEqualTo("/file"))
                .willReturn(aResponse().withBody("{\"fileId\": 1, \"token\": \"t\"}")));
        stubFor(post(urlPathEqualTo("/image"))
                .willReturn(aResponse().withBody("{\"photos\": {}}")));
        UploadEndpoint file = new UploadEndpoint(wmInfo.getHttpBaseUrl() + "/file", null);
        UploadEndpoint image = new UploadEndpoint(wmInfo.getHttpBaseUrl() + "/image", null);
        UploadLimits limits = UploadLimits.builder().maxFileBytes(1).maxImageBytes(2).build();
        Path path = Files.write(dir.resolve("img"), new byte[2]);

        try (MaxUploadAPI uploads = uploadsWith(limits)) {
            assertThat(uploads.uploadFile(file, new byte[1], "x").token()).isEqualTo("t");
            assertThat(uploads.uploadImage(image, path.toFile()).photos()).isEmpty();
        }
    }

    @Test
    void mediaAcceptsExactPayloadLimitsAndUsesEndpointToken(WireMockRuntimeInfo wmInfo, @TempDir Path dir)
            throws IOException {
        stubFor(post(urlPathEqualTo("/upload")).willReturn(aResponse().withBody("<retval>1</retval>")));
        UploadEndpoint endpoint = new UploadEndpoint(wmInfo.getHttpBaseUrl() + "/upload", "token");
        UploadLimits limits = UploadLimits.builder().maxVideoBytes(2).maxAudioBytes(3).build();
        Path path = Files.writeString(dir.resolve("x"), "abc");

        try (MaxUploadAPI uploads = uploadsWith(limits)) {
            assertThat(uploads.uploadMedia(endpoint, UploadType.VIDEO, new byte[2], "x").retval()).isOne();
            assertThat(uploads.uploadMedia(endpoint, UploadType.AUDIO, path.toFile()).token()).isEqualTo("token");
            assertThat(uploads.uploadMedia(endpoint, path, "x").retval()).isOne();
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, new byte[4], "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("limit 3");
        }
        verify(3, postRequestedFor(urlPathEqualTo("/upload")));
        verify(2, postRequestedFor(urlPathEqualTo("/upload")).withRequestBody(containing("abc")));
    }

    @Test
    void genericMediaIsUnlimitedIfEitherLimitIsZero(WireMockRuntimeInfo wmInfo) {
        stubFor(post(urlPathEqualTo("/upload")).willReturn(aResponse().withBody("<retval>1</retval>")));
        UploadEndpoint endpoint = new UploadEndpoint(wmInfo.getHttpBaseUrl() + "/upload", "token");
        UploadLimits noAudio = UploadLimits.builder().maxAudioBytes(0).maxVideoBytes(1)
                .maxFilenameCodePoints(0).build();
        UploadLimits noVideo = UploadLimits.builder().maxAudioBytes(1).maxVideoBytes(0)
                .maxFilenameCodePoints(1).build();

        try (MaxUploadAPI first = uploadsWith(noAudio);
                MaxUploadAPI second = uploadsWith(noVideo)) {
            first.uploadMedia(endpoint, new byte[2], "x".repeat(201));
            second.uploadMedia(endpoint, new byte[2], "x");
            assertThatThrownBy(() -> first.uploadMedia(endpoint, UploadType.VIDEO, new byte[2], "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("bytes");
            assertThatThrownBy(() -> second.uploadMedia(endpoint, UploadType.VIDEO, new byte[2], "xx"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("code points");
        }
        verify(2, postRequestedFor(urlPathEqualTo("/upload")));
    }

    @Test
    void typedMediaRequiresAudioOrVideoAndToken(WireMockRuntimeInfo wmInfo) {
        UploadEndpoint endpoint = new UploadEndpoint(wmInfo.getHttpBaseUrl() + "/upload", "token");
        UploadEndpoint missingToken = new UploadEndpoint(endpoint.url(), null);
        try (MaxUploadAPI uploads = new MaxUploadAPI(TestSerializers.create())) {
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, UploadType.IMAGE, new byte[1], "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("AUDIO or VIDEO");
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, UploadType.FILE, Path.of("missing"), "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("AUDIO or VIDEO");
            assertThatThrownBy(() -> uploads.uploadMedia(endpoint, null, new byte[1], "x"))
                    .isInstanceOf(NullPointerException.class).hasMessageContaining("type");
            assertThatThrownBy(() -> uploads.uploadMedia(missingToken, UploadType.AUDIO, new byte[1], "x"))
                    .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("token");
        }
        verify(0, postRequestedFor(urlPathEqualTo("/upload")));
    }

    private static MaxUploadAPI uploadsWith(UploadLimits limits) {
        return new MaxUploadAPI(TestSerializers.create(), MaxClientConfig.builder().uploadLimits(limits).build());
    }

    // ===== Common =====

    @Test
    void throwsOnNonSuccessHttpStatus(WireMockRuntimeInfo wmInfo) {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse()
                        .withStatus(500)
                        .withBody("Internal Server Error")));

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(
                    wmInfo.getHttpBaseUrl() + "/upload", null);
            assertThatThrownBy(() -> uploadApi.uploadFile(
                    endpoint, "test".getBytes(), "test.txt"))
                    .isInstanceOf(MaxClientException.class)
                    .hasMessageContaining("500");
        }
    }

    @Test
    void constructsWithExplicitSerializer() {
        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            assertThat(uploadApi).isNotNull();
        }
    }

    @Test
    void closeIsIdempotentAndDoesNotThrow() {
        MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create());
        uploadApi.close();
        // Calling close() a second time should not throw
        uploadApi.close();
    }

    // ===== Configuration and safety =====

    @Test
    void filenameCannotBreakOutOfTheContentDisposition(WireMockRuntimeInfo wmInfo) {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse().withStatus(200)
                        .withBody("{\"fileId\": 1, \"token\": \"t\"}")));

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create())) {
            UploadEndpoint endpoint = new UploadEndpoint(wmInfo.getHttpBaseUrl() + "/upload", null);
            uploadApi.uploadFile(endpoint, "x".getBytes(),
                    "a\"; name=\"evil\r\nX-Injected: 1.txt");
        }

        verify(postRequestedFor(urlPathEqualTo("/upload"))
                .withRequestBody(containing(
                        "filename=\"a%22; name=%22evil%0D%0AX-Injected: 1.txt\"")));
    }

    @Test
    void escapeFilenameLeavesOrdinaryNamesAlone() {
        assertThat(MaxUploadAPI.escapeFilename("фото 1.jpg")).isEqualTo("фото 1.jpg");
    }

    @Test
    void uploadIsAbortedAfterTheUploadTimeout(WireMockRuntimeInfo wmInfo) {
        stubFor(post(urlPathEqualTo("/upload"))
                .willReturn(aResponse().withStatus(200).withFixedDelay(3000)
                        .withBody("{\"fileId\": 1, \"token\": \"t\"}")));

        try (MaxUploadAPI uploadApi = new MaxUploadAPI(TestSerializers.create(),
                MaxClientConfig.defaults(), Duration.ofMillis(200))) {
            UploadEndpoint endpoint = new UploadEndpoint(wmInfo.getHttpBaseUrl() + "/upload", null);
            assertThatThrownBy(() -> uploadApi.uploadFile(endpoint, "x".getBytes(), "x.txt"))
                    .isInstanceOf(MaxClientException.class)
                    .hasCauseInstanceOf(HttpTimeoutException.class);
        }
    }

    @Test
    void uploadTimeoutMustBePositive() {
        assertThatThrownBy(() -> new MaxUploadAPI(TestSerializers.create(),
                MaxClientConfig.defaults(), Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void apiCreatesUploadsWithItsSerializer() {
        try (MaxBotAPI api = MaxBotAPI.create("token");
                MaxUploadAPI uploads = api.uploads()) {
            assertThat(uploads).isNotNull();
        }
    }
}
