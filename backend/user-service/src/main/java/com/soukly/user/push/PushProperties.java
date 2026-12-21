package com.soukly.user.push;

import java.net.URI;
import java.nio.file.Path;
import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Push notifications of the mobile app (MOB-06), bound from {@code soukly.user.push.*}.
 *
 * @param credentialsFile      service account key of the Firebase project, a JSON file mounted next to the service
 *                             ({@code FCM_CREDENTIALS_FILE}), never in the repository; empty = push turned off
 * @param fcmBaseUrl           origin of the Firebase Cloud Messaging HTTP v1 API (changed by the tests only)
 * @param connectTimeout       connection to Google
 * @param readTimeout          answer of Google
 * @param maxDevicesPerAccount devices an account keeps, the ones seen last
 */
@ConfigurationProperties("soukly.user.push")
public record PushProperties(Path credentialsFile,
        @DefaultValue("https://fcm.googleapis.com") URI fcmBaseUrl,
        @DefaultValue("5s") Duration connectTimeout,
        @DefaultValue("5s") Duration readTimeout,
        @DefaultValue("10") int maxDevicesPerAccount) {

    boolean configured() {
        return credentialsFile != null && !credentialsFile.toString().isBlank();
    }
}
