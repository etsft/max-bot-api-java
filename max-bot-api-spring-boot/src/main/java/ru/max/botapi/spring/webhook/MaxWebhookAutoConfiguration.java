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

package ru.max.botapi.spring.webhook;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.web.servlet.DispatcherServlet;

import ru.max.botapi.client.MaxBotAPI;
import ru.max.botapi.client.MaxClientConfig;
import ru.max.botapi.core.MaxSerializer;
import ru.max.botapi.core.UpdateHandler;
import ru.max.botapi.spring.ConditionalOnMaxBotMode;
import ru.max.botapi.spring.MaxBotMode;
import ru.max.botapi.spring.MaxBotProperties;

/**
 * Spring Boot auto-configuration for the MAX Bot API webhook integration.
 *
 * <p>Activates when {@link DispatcherServlet} (Spring MVC) and
 * {@link MaxBotAPI} are on the classpath and the property
 * {@code max.bot.mode} is set to {@code webhook}.</p>
 *
 * <p>This configuration does not create its own web server — it registers
 * a {@link MaxWebhookController} into the host application's existing
 * {@link DispatcherServlet}. All beans are overridable via
 * {@code @ConditionalOnMissingBean}.</p>
 *
 * <p>The user must provide an {@link UpdateHandler} bean — this is
 * intentional, as the handler contains application-specific business
 * logic. The same handler bean works for both webhook and long-polling
 * modes.</p>
 *
 * @see MaxWebhookProperties
 * @see MaxWebhookController
 * @see MaxWebhookRegistrar
 * @see MaxBotMode
 */
@AutoConfiguration
@ConditionalOnClass({DispatcherServlet.class, MaxBotAPI.class})
@ConditionalOnMaxBotMode(MaxBotMode.WEBHOOK)
@EnableConfigurationProperties({MaxBotProperties.class,
        MaxWebhookProperties.class})
public class MaxWebhookAutoConfiguration {

    /** Bean name of the executor used when {@code max.bot.webhook.async-dispatch} is enabled. */
    public static final String DISPATCH_EXECUTOR = "maxWebhookDispatchExecutor";

    /**
     * Creates a {@link MaxBotAPI} from the configured bot token and upload limits.
     *
     * <p>Only created when no {@code MaxBotAPI} bean is already present
     * and the {@code max.bot.webhook.token} property is set.</p>
     *
     * @param properties the webhook configuration
     * @param botProperties the settings shared by delivery modes
     * @return a new {@code MaxBotAPI} instance
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnProperty(prefix = "max.bot.webhook", name = "token")
    public MaxBotAPI maxBotAPI(MaxWebhookProperties properties, MaxBotProperties botProperties) {
        MaxClientConfig config = MaxClientConfig.builder()
                .uploadLimits(botProperties.getUploads().toUploadLimits())
                .build();
        return MaxBotAPI.create(properties.getToken(), config);
    }

    /**
     * Extracts the {@link MaxSerializer} from the existing
     * {@link MaxBotAPI} bean.
     *
     * <p>This ensures the webhook controller uses the same serializer
     * instance as the API client, eliminating the need for the user
     * to declare a {@code MaxSerializer} bean manually.</p>
     *
     * @param api the MAX Bot API instance
     * @return the serializer used by the API client
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(MaxBotAPI.class)
    public MaxSerializer maxSerializer(MaxBotAPI api) {
        return api.serializer();
    }

    /**
     * Creates the executor the webhook handler runs on once the response has been sent.
     *
     * <p>Only created when {@code max.bot.webhook.async-dispatch} is {@code true}. Each update
     * gets its own virtual thread; closing the executor on shutdown waits for updates already
     * being handled.</p>
     *
     * @return a new virtual-thread-per-task executor
     */
    @Bean(name = DISPATCH_EXECUTOR, destroyMethod = "close")
    @ConditionalOnMissingBean(name = DISPATCH_EXECUTOR)
    @ConditionalOnProperty(
            prefix = "max.bot.webhook",
            name = "async-dispatch",
            havingValue = "true")
    public ExecutorService maxWebhookDispatchExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }

    /**
     * Creates the webhook controller that handles incoming POST requests.
     *
     * <p>Only created when an {@link UpdateHandler} bean is present and
     * no custom {@code MaxWebhookController} bean exists.</p>
     *
     * @param handler          the user-provided update handler
     * @param serializer       the JSON serializer
     * @param properties       the webhook configuration
     * @param dispatchExecutor the executor the handler runs on after responding, if
     *                         asynchronous dispatch is enabled
     * @return a new controller instance
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean({UpdateHandler.class, MaxSerializer.class})
    public MaxWebhookController maxWebhookController(
            UpdateHandler handler,
            MaxSerializer serializer,
            MaxWebhookProperties properties,
            @Qualifier(DISPATCH_EXECUTOR) ObjectProvider<ExecutorService> dispatchExecutor) {
        return new MaxWebhookController(handler, serializer, properties,
                dispatchExecutor.getIfAvailable());
    }

    /**
     * Creates the lifecycle registrar that registers/unregisters the
     * webhook URL with the MAX platform.
     *
     * <p>Only created when a {@link MaxBotAPI} bean is present and
     * {@code max.bot.webhook.auto-register} is {@code true}
     * (the default).</p>
     *
     * @param api        the MAX Bot API instance
     * @param properties the webhook configuration
     * @return a new registrar instance
     */
    @Bean
    @ConditionalOnMissingBean
    @ConditionalOnBean(MaxBotAPI.class)
    @ConditionalOnProperty(
            prefix = "max.bot.webhook",
            name = "auto-register",
            havingValue = "true",
            matchIfMissing = true)
    public MaxWebhookRegistrar maxWebhookRegistrar(
            MaxBotAPI api,
            MaxWebhookProperties properties) {
        return new MaxWebhookRegistrar(api, properties);
    }
}
