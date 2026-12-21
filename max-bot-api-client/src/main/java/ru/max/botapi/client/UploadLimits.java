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

import java.time.Duration;
import java.util.Objects;

/**
 * Per-client limits for uploads. All limits are inclusive. A zero value (or
 * {@link Duration#ZERO}) disables just that check. Limits cannot be negative.
 *
 * @param maxImageBytes         maximum image size in bytes
 * @param maxVideoBytes         maximum video size in bytes
 * @param maxAudioBytes         maximum audio size in bytes
 * @param maxFileBytes          maximum generic file size in bytes
 * @param maxFilenameCodePoints maximum Unicode code points in the filename including its extension
 * @param maxImageWidth         maximum image width in pixels
 * @param maxImageHeight        maximum image height in pixels
 * @param maxAudioDuration      maximum audio duration
 */
public record UploadLimits(
        long maxImageBytes,
        long maxVideoBytes,
        long maxAudioBytes,
        long maxFileBytes,
        int maxFilenameCodePoints,
        int maxImageWidth,
        int maxImageHeight,
        Duration maxAudioDuration
) {

    private static final long MIB = 1024L * 1024;

    /** Creates limits with the supplied non-negative values. */
    public UploadLimits {
        requireNonNegative(maxImageBytes, "maxImageBytes");
        requireNonNegative(maxVideoBytes, "maxVideoBytes");
        requireNonNegative(maxAudioBytes, "maxAudioBytes");
        requireNonNegative(maxFileBytes, "maxFileBytes");
        requireNonNegative(maxFilenameCodePoints, "maxFilenameCodePoints");
        requireNonNegative(maxImageWidth, "maxImageWidth");
        requireNonNegative(maxImageHeight, "maxImageHeight");
        Objects.requireNonNull(maxAudioDuration, "maxAudioDuration must not be null");
        if (maxAudioDuration.isNegative()) {
            throw new IllegalArgumentException("maxAudioDuration must not be negative");
        }
    }

    private static void requireNonNegative(long value, String name) {
        if (value < 0) {
            throw new IllegalArgumentException(name + " must not be negative");
        }
    }

    /**
     * Returns the default limits.
     *
     * @return the default limits
     */
    public static UploadLimits defaults() {
        return builder().build();
    }

    /**
     * Creates a builder initialized with the default limits.
     *
     * @return a new builder
     */
    public static Builder builder() {
        return new Builder();
    }

    /** Builder for {@link UploadLimits}. */
    public static final class Builder {

        private long maxImageBytes = 50 * MIB;
        private long maxVideoBytes = 250 * MIB;
        private long maxAudioBytes = 256 * MIB;
        private long maxFileBytes = 4 * 1024 * MIB;
        private int maxFilenameCodePoints = 200;
        private int maxImageWidth = 7680;
        private int maxImageHeight = 7680;
        private Duration maxAudioDuration = Duration.ofMinutes(60);

        private Builder() {
        }

        /**
         * Sets the maximum image size in bytes.
         *
         * @param maxImageBytes the limit, or {@code 0} to disable this check
         * @return this builder
         */
        public Builder maxImageBytes(long maxImageBytes) {
            this.maxImageBytes = maxImageBytes;
            return this;
        }

        /**
         * Sets the maximum video size in bytes.
         *
         * @param maxVideoBytes the limit, or {@code 0} to disable this check
         * @return this builder
         */
        public Builder maxVideoBytes(long maxVideoBytes) {
            this.maxVideoBytes = maxVideoBytes;
            return this;
        }

        /**
         * Sets the maximum audio size in bytes.
         *
         * @param maxAudioBytes the limit, or {@code 0} to disable this check
         * @return this builder
         */
        public Builder maxAudioBytes(long maxAudioBytes) {
            this.maxAudioBytes = maxAudioBytes;
            return this;
        }

        /**
         * Sets the maximum generic file size in bytes.
         *
         * @param maxFileBytes the limit, or {@code 0} to disable this check
         * @return this builder
         */
        public Builder maxFileBytes(long maxFileBytes) {
            this.maxFileBytes = maxFileBytes;
            return this;
        }

        /**
         * Sets the maximum Unicode code points in the filename including its extension.
         *
         * @param maxFilenameCodePoints the limit, or {@code 0} to disable this check
         * @return this builder
         */
        public Builder maxFilenameCodePoints(int maxFilenameCodePoints) {
            this.maxFilenameCodePoints = maxFilenameCodePoints;
            return this;
        }

        /**
         * Sets the maximum image width in pixels.
         *
         * @param maxImageWidth the limit, or {@code 0} to disable this check
         * @return this builder
         */
        public Builder maxImageWidth(int maxImageWidth) {
            this.maxImageWidth = maxImageWidth;
            return this;
        }

        /**
         * Sets the maximum image height in pixels.
         *
         * @param maxImageHeight the limit, or {@code 0} to disable this check
         * @return this builder
         */
        public Builder maxImageHeight(int maxImageHeight) {
            this.maxImageHeight = maxImageHeight;
            return this;
        }

        /**
         * Sets the maximum audio duration.
         *
         * @param maxAudioDuration the limit, or {@code Duration.ZERO} to disable this check
         * @return this builder
         */
        public Builder maxAudioDuration(Duration maxAudioDuration) {
            this.maxAudioDuration = maxAudioDuration;
            return this;
        }

        /**
         * Builds an immutable set of limits.
         *
         * @return the configured limits
         * @throws IllegalArgumentException if a limit is negative
         */
        public UploadLimits build() {
            return new UploadLimits(maxImageBytes, maxVideoBytes, maxAudioBytes, maxFileBytes,
                    maxFilenameCodePoints, maxImageWidth, maxImageHeight, maxAudioDuration);
        }
    }
}
