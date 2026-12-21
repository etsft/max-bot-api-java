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

package ru.max.botapi.spring;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

import ru.max.botapi.client.UploadLimits;
import ru.max.botapi.model.Nullable;

/**
 * Root configuration properties for the MAX Bot API Spring Boot integration.
 *
 * <p>Bound under the {@code max.bot} prefix. The {@code mode} property
 * selects the update delivery mechanism and must be set explicitly —
 * there is no default value.</p>
 *
 * <p>Example configuration:</p>
 * <pre>{@code
 * max:
 *   bot:
 *     mode: longpolling   # or "webhook"
 * }</pre>
 *
 * @see MaxBotMode
 */
@ConfigurationProperties(prefix = "max.bot")
public class MaxBotProperties {

    /**
     * The update delivery mode. Must be set to either {@code webhook} or
     * {@code longpolling}. When not set, neither auto-configuration activates.
     */
    @Nullable
    private MaxBotMode mode;

    /** Limits shared by both delivery modes for the auto-configured API client. */
    private final Uploads uploads = new Uploads();

    /**
     * Returns the configured update delivery mode.
     *
     * @return the mode, or {@code null} if not configured
     */
    @Nullable
    public MaxBotMode getMode() {
        return mode;
    }

    /**
     * Sets the update delivery mode.
     *
     * @param mode the delivery mode
     */
    public void setMode(MaxBotMode mode) {
        this.mode = mode;
    }

    /**
     * Returns the settings under {@code max.bot.uploads}.
     *
     * @return the upload settings
     */
    public Uploads getUploads() {
        return uploads;
    }

    /**
     * Upload limits for the auto-configured client. A zero value disables the corresponding
     * check. Image dimensions and audio duration are checked only for caller-supplied metadata.
     */
    public static class Uploads {

        private static final UploadLimits DEFAULTS = UploadLimits.defaults();

        /** Maximum image size in bytes. */
        private long maxImageBytes = DEFAULTS.maxImageBytes();

        /** Maximum video size in bytes. */
        private long maxVideoBytes = DEFAULTS.maxVideoBytes();

        /** Maximum audio size in bytes. */
        private long maxAudioBytes = DEFAULTS.maxAudioBytes();

        /** Maximum generic file size in bytes. */
        private long maxFileBytes = DEFAULTS.maxFileBytes();

        /** Maximum filename length in Unicode code points including the extension. */
        private int maxFilenameCodePoints = DEFAULTS.maxFilenameCodePoints();

        /** Maximum image width in pixels. */
        private int maxImageWidth = DEFAULTS.maxImageWidth();

        /** Maximum image height in pixels. */
        private int maxImageHeight = DEFAULTS.maxImageHeight();

        /** Maximum audio duration. */
        private Duration maxAudioDuration = DEFAULTS.maxAudioDuration();

        /** Creates settings initialized from {@link UploadLimits#defaults()}. */
        public Uploads() {
        }

        /** {@return the maximum image size in bytes} */
        public long getMaxImageBytes() {
            return maxImageBytes;
        }

        /**
         * Sets the maximum image size in bytes.
         *
         * @param maxImageBytes the configured limit
         */
        public void setMaxImageBytes(long maxImageBytes) {
            this.maxImageBytes = maxImageBytes;
        }

        /** {@return the maximum video size in bytes} */
        public long getMaxVideoBytes() {
            return maxVideoBytes;
        }

        /**
         * Sets the maximum video size in bytes.
         *
         * @param maxVideoBytes the configured limit
         */
        public void setMaxVideoBytes(long maxVideoBytes) {
            this.maxVideoBytes = maxVideoBytes;
        }

        /** {@return the maximum audio size in bytes} */
        public long getMaxAudioBytes() {
            return maxAudioBytes;
        }

        /**
         * Sets the maximum audio size in bytes.
         *
         * @param maxAudioBytes the configured limit
         */
        public void setMaxAudioBytes(long maxAudioBytes) {
            this.maxAudioBytes = maxAudioBytes;
        }

        /** {@return the maximum generic file size in bytes} */
        public long getMaxFileBytes() {
            return maxFileBytes;
        }

        /**
         * Sets the maximum generic file size in bytes.
         *
         * @param maxFileBytes the configured limit
         */
        public void setMaxFileBytes(long maxFileBytes) {
            this.maxFileBytes = maxFileBytes;
        }

        /** {@return the maximum filename length in Unicode code points including the extension} */
        public int getMaxFilenameCodePoints() {
            return maxFilenameCodePoints;
        }

        /**
         * Sets the maximum filename length in Unicode code points including the extension.
         *
         * @param maxFilenameCodePoints the configured limit
         */
        public void setMaxFilenameCodePoints(int maxFilenameCodePoints) {
            this.maxFilenameCodePoints = maxFilenameCodePoints;
        }

        /** {@return the maximum image width in pixels} */
        public int getMaxImageWidth() {
            return maxImageWidth;
        }

        /**
         * Sets the maximum image width in pixels.
         *
         * @param maxImageWidth the configured limit
         */
        public void setMaxImageWidth(int maxImageWidth) {
            this.maxImageWidth = maxImageWidth;
        }

        /** {@return the maximum image height in pixels} */
        public int getMaxImageHeight() {
            return maxImageHeight;
        }

        /**
         * Sets the maximum image height in pixels.
         *
         * @param maxImageHeight the configured limit
         */
        public void setMaxImageHeight(int maxImageHeight) {
            this.maxImageHeight = maxImageHeight;
        }

        /** {@return the maximum audio duration} */
        public Duration getMaxAudioDuration() {
            return maxAudioDuration;
        }

        /**
         * Sets the maximum audio duration.
         *
         * @param maxAudioDuration the configured limit
         */
        public void setMaxAudioDuration(Duration maxAudioDuration) {
            this.maxAudioDuration = maxAudioDuration;
        }

        /**
         * Converts the bound properties to immutable client limits.
         *
         * @return the configured limits
         * @throws IllegalArgumentException if any limit is negative
         */
        public UploadLimits toUploadLimits() {
            return new UploadLimits(maxImageBytes, maxVideoBytes, maxAudioBytes, maxFileBytes,
                    maxFilenameCodePoints, maxImageWidth, maxImageHeight, maxAudioDuration);
        }
    }
}
