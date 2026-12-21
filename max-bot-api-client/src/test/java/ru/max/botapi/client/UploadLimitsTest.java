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

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class UploadLimitsTest {

    @Test
    void defaultsUseBinaryUnitsAndLongFileSizes() {
        UploadLimits defaults = UploadLimits.defaults();
        assertThat(defaults).isEqualTo(UploadLimits.builder().build());
        assertThat(defaults.maxImageBytes()).isEqualTo(50L << 20);
        assertThat(defaults.maxVideoBytes()).isEqualTo(250L << 20);
        assertThat(defaults.maxAudioBytes()).isEqualTo(256L << 20);
        assertThat(defaults.maxFileBytes()).isEqualTo(4_294_967_296L);
        assertThat(defaults.maxFilenameCodePoints()).isEqualTo(200);
        assertThat(defaults.maxImageWidth()).isEqualTo(7680);
        assertThat(defaults.maxImageHeight()).isEqualTo(7680);
        assertThat(defaults.maxAudioDuration()).isEqualTo(Duration.ofHours(1));
    }

    @Test
    void builderOverridesAllLimits() {
        UploadLimits limits = UploadLimits.builder()
                .maxImageBytes(1).maxVideoBytes(2).maxAudioBytes(3).maxFileBytes(Long.MAX_VALUE)
                .maxFilenameCodePoints(5).maxImageWidth(6).maxImageHeight(7)
                .maxAudioDuration(Duration.ofNanos(8)).build();

        assertThat(limits).isEqualTo(new UploadLimits(1, 2, 3, Long.MAX_VALUE, 5, 6, 7, Duration.ofNanos(8)));
    }

    @Test
    void acceptsZeroLimits() {
        UploadLimits limits = UploadLimits.builder()
                .maxImageBytes(0).maxVideoBytes(0).maxAudioBytes(0).maxFileBytes(0)
                .maxFilenameCodePoints(0).maxImageWidth(0).maxImageHeight(0)
                .maxAudioDuration(Duration.ZERO).build();

        assertThat(limits).isEqualTo(new UploadLimits(0, 0, 0, 0, 0, 0, 0, Duration.ZERO));
    }

    @Test
    void rejectsNegativeLimits() {
        assertThatThrownBy(() -> UploadLimits.builder().maxImageBytes(-1).build())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxImageBytes");
        assertThatThrownBy(() -> UploadLimits.builder().maxVideoBytes(-1).build())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxVideoBytes");
        assertThatThrownBy(() -> UploadLimits.builder().maxAudioBytes(-1).build())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxAudioBytes");
        assertThatThrownBy(() -> UploadLimits.builder().maxFileBytes(-1).build())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxFileBytes");
        assertThatThrownBy(() -> UploadLimits.builder().maxFilenameCodePoints(-1).build())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxFilenameCodePoints");
        assertThatThrownBy(() -> UploadLimits.builder().maxImageWidth(-1).build())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxImageWidth");
        assertThatThrownBy(() -> UploadLimits.builder().maxImageHeight(-1).build())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxImageHeight");
        assertThatThrownBy(() -> UploadLimits.builder().maxAudioDuration(Duration.ofNanos(-1)).build())
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("maxAudioDuration");
    }

    @Test
    void rejectsNullDuration() {
        assertThatThrownBy(() -> UploadLimits.builder().maxAudioDuration(null).build())
                .isInstanceOf(NullPointerException.class).hasMessageContaining("maxAudioDuration");
    }

    @Test
    void imageDimensionsHaveIndependentInclusiveBounds() {
        UploadLimits limits = UploadLimits.builder().maxImageWidth(12).maxImageHeight(34).build();
        limits.validateImageDimensions(12, 34);
        assertThatThrownBy(() -> limits.validateImageDimensions(13, 34))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("width");
        assertThatThrownBy(() -> limits.validateImageDimensions(12, 35))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("height");

        UploadLimits noWidth = UploadLimits.builder().maxImageWidth(0).build();
        noWidth.validateImageDimensions(Integer.MAX_VALUE, 7680);
        assertThatThrownBy(() -> noWidth.validateImageDimensions(1, 7681))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("height");
        UploadLimits.builder().maxImageHeight(0).build().validateImageDimensions(7680, Integer.MAX_VALUE);
    }

    @Test
    void audioDurationIsCheckedWithoutRounding() {
        UploadLimits limits = UploadLimits.defaults();
        limits.validateAudioDuration(Duration.ZERO);
        limits.validateAudioDuration(Duration.ofHours(1));
        assertThatThrownBy(() -> limits.validateAudioDuration(Duration.ofHours(1).plusNanos(1)))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("duration");
        UploadLimits.builder().maxAudioDuration(Duration.ZERO).build().validateAudioDuration(Duration.ofDays(1));
    }

    @Test
    void rejectsInvalidMetadata() {
        UploadLimits limits = UploadLimits.defaults();
        assertThatThrownBy(() -> limits.validateImageDimensions(-1, 1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> limits.validateImageDimensions(1, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> limits.validateAudioDuration(Duration.ofNanos(-1)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> limits.validateAudioDuration(null))
                .isInstanceOf(NullPointerException.class);
    }
}
