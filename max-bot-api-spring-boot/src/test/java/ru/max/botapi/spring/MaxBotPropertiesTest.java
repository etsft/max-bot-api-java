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

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

import ru.max.botapi.client.UploadLimits;

import static org.assertj.core.api.Assertions.assertThat;

class MaxBotPropertiesTest {

    @Test
    void defaultValues() {
        MaxBotProperties props = new MaxBotProperties();
        assertThat(props.getMode()).isNull();
        assertThat(props.getUploads().toUploadLimits()).isEqualTo(UploadLimits.defaults());
    }

    @Test
    void uploadsBindFromEnvironment() {
        new ApplicationContextRunner()
                .withUserConfiguration(BindingConfig.class)
                .withPropertyValues(
                        "max.bot.uploads.max-image-bytes=1",
                        "max.bot.uploads.max-video-bytes=2",
                        "max.bot.uploads.max-audio-bytes=3",
                        "max.bot.uploads.max-file-bytes=5000000000",
                        "max.bot.uploads.max-filename-code-points=5",
                        "max.bot.uploads.max-image-width=6",
                        "max.bot.uploads.max-image-height=7",
                        "max.bot.uploads.max-audio-duration=8m")
                .run(context -> {
                    MaxBotProperties.Uploads uploads = context.getBean(MaxBotProperties.class).getUploads();
                    assertThat(uploads.toUploadLimits()).isEqualTo(
                            new UploadLimits(1, 2, 3, 5_000_000_000L, 5, 6, 7, Duration.ofMinutes(8)));
                });
    }

    @Test
    void zeroAudioDurationDisablesOnlyDurationCheck() {
        new ApplicationContextRunner()
                .withUserConfiguration(BindingConfig.class)
                .withPropertyValues("max.bot.uploads.max-audio-duration=0s")
                .run(context -> {
                    MaxBotProperties.Uploads uploads = context.getBean(MaxBotProperties.class).getUploads();
                    assertThat(uploads.toUploadLimits()).isEqualTo(UploadLimits.builder()
                            .maxAudioDuration(Duration.ZERO).build());
                });
    }

    @Test
    void setterAndGetter() {
        MaxBotProperties props = new MaxBotProperties();

        props.setMode(MaxBotMode.WEBHOOK);
        assertThat(props.getMode()).isEqualTo(MaxBotMode.WEBHOOK);

        props.setMode(MaxBotMode.LONGPOLLING);
        assertThat(props.getMode()).isEqualTo(MaxBotMode.LONGPOLLING);
    }

    @Test
    void propertiesBindFromEnvironment_webhook() {
        new ApplicationContextRunner()
                .withUserConfiguration(BindingConfig.class)
                .withPropertyValues("max.bot.mode=webhook")
                .run(context -> {
                    MaxBotProperties properties =
                            context.getBean(MaxBotProperties.class);
                    assertThat(properties.getMode())
                            .isEqualTo(MaxBotMode.WEBHOOK);
                });
    }

    @Test
    void propertiesBindFromEnvironment_longpolling() {
        new ApplicationContextRunner()
                .withUserConfiguration(BindingConfig.class)
                .withPropertyValues("max.bot.mode=longpolling")
                .run(context -> {
                    MaxBotProperties properties =
                            context.getBean(MaxBotProperties.class);
                    assertThat(properties.getMode())
                            .isEqualTo(MaxBotMode.LONGPOLLING);
                });
    }

    @Test
    void propertiesDefaultsWhenNoValuesSet() {
        new ApplicationContextRunner()
                .withUserConfiguration(BindingConfig.class)
                .run(context -> {
                    MaxBotProperties properties =
                            context.getBean(MaxBotProperties.class);
                    assertThat(properties.getMode()).isNull();
                });
    }

    @Test
    void modeEnum_hasExpectedValues() {
        assertThat(MaxBotMode.values())
                .containsExactly(MaxBotMode.WEBHOOK,
                        MaxBotMode.LONGPOLLING,
                        MaxBotMode.NONE);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(MaxBotProperties.class)
    static class BindingConfig {
    }
}
