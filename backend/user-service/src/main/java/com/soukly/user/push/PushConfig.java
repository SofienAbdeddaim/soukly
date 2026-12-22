package com.soukly.user.push;

import java.time.Clock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.ResourceBundleMessageSource;

import tools.jackson.databind.json.JsonMapper;

/**
 * Push notifications (MOB-06): sent through Firebase Cloud Messaging when {@code FCM_CREDENTIALS_FILE} is set, turned
 * off otherwise (the devices are still recorded, so that they receive the notifications once it is set).
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(PushProperties.class)
class PushConfig {

    private static final Logger log = LoggerFactory.getLogger(PushConfig.class);

    @Bean
    PushSender pushSender(PushProperties properties, JsonMapper json, Clock clock) {
        if (!properties.configured()) {
            log.info("Push notifications are turned off: FCM_CREDENTIALS_FILE is not set");
            return new DisabledPushSender();
        }
        FcmCredentials credentials = FcmCredentials.read(properties.credentialsFile(), json);
        log.info("Push notifications through Firebase Cloud Messaging, project {}", credentials.projectId());
        return new FcmPushSender(credentials, properties, json, clock);
    }

    /** Texts of the notifications, {@code push/messages_{fr,ar,en}.properties}. */
    @Bean
    ResourceBundleMessageSource pushMessages() {
        ResourceBundleMessageSource messages = new ResourceBundleMessageSource();
        messages.setBasename("push/messages");
        messages.setDefaultEncoding("UTF-8");
        messages.setFallbackToSystemLocale(false);
        // Every text goes through MessageFormat, with or without arguments: '' is always one apostrophe
        messages.setAlwaysUseMessageFormat(true);
        return messages;
    }
}
