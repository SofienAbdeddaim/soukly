package com.soukly.user.push;

import java.net.URI;
import java.net.http.HttpClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link PushSender} over the Firebase Cloud Messaging HTTP v1 API, for Android and for iOS (through the APNs key
 * uploaded in the Firebase project), to the Firebase Installation ID (FID) of each device, which the app registers:
 * {@code POST /v1/projects/{project}/messages:send} with an OAuth 2.0 access token
 * of the service account (scope {@code firebase.messaging}), obtained with a signed JWT assertion and kept until a
 * few minutes before it expires.
 *
 * <p>A token is forgotten when FCM answers {@code UNREGISTERED} (the app was uninstalled or the token renewed),
 * {@code SENDER_ID_MISMATCH} (an id of another Firebase project) or {@code INVALID_ARGUMENT} about the registration
 * token or installation id: the {@code errorCode} of the {@code google.firebase.fcm.v1.FcmError} detail of the answer. Tokens and texts
 * are never logged.
 */
final class FcmPushSender implements PushSender {

    private static final Logger log = LoggerFactory.getLogger(FcmPushSender.class);

    static final String SCOPE = "https://www.googleapis.com/auth/firebase.messaging";
    private static final String FCM_ERROR = "type.googleapis.com/google.firebase.fcm.v1.FcmError";
    private static final Duration ASSERTION_LIFETIME = Duration.ofHours(1);
    /** An access token is renewed this long before it expires. */
    private static final Duration RENEW_BEFORE = Duration.ofMinutes(5);

    private final FcmCredentials credentials;
    private final RestClient client;
    private final URI sendUri;
    private final JsonMapper json;
    private final Clock clock;
    private AccessToken accessToken;

    private record AccessToken(String value, Instant expiresAt) {
    }

    FcmPushSender(FcmCredentials credentials, PushProperties properties, JsonMapper json, Clock clock) {
        this.credentials = credentials;
        this.json = json;
        this.clock = clock;
        HttpClient http = HttpClient.newBuilder().connectTimeout(properties.connectTimeout()).build();
        JdkClientHttpRequestFactory requests = new JdkClientHttpRequestFactory(http);
        requests.setReadTimeout(properties.readTimeout());
        this.client = RestClient.builder().requestFactory(requests).build();
        this.sendUri = URI.create(properties.fcmBaseUrl().toString().replaceAll("/+$", "") + "/v1/projects/"
                + credentials.projectId() + "/messages:send");
    }

    @Override
    public boolean enabled() {
        return true;
    }

    @Override
    public Result send(String token, PushMessage message) {
        String bearer;
        try {
            bearer = accessToken();
        } catch (RuntimeException e) {
            log.warn("No access token for Firebase Cloud Messaging: {}", e.getMessage());
            return Result.FAILED;
        }
        try {
            client.post().uri(sendUri)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + bearer)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(json.writeValueAsString(Map.of("message", body(token, message))))
                    .retrieve()
                    .toBodilessEntity();
            return Result.SENT;
        } catch (RestClientResponseException e) {
            if (e.getStatusCode().value() == 401) {
                forgetAccessToken();
            }
            String code = errorCode(e.getResponseBodyAsString());
            boolean invalid = "UNREGISTERED".equals(code) || "SENDER_ID_MISMATCH".equals(code)
                    || "INVALID_ARGUMENT".equals(code) && mentionsToken(e.getResponseBodyAsString());
            log.info("Firebase Cloud Messaging refused a notification: HTTP {} {}{}", e.getStatusCode().value(),
                    code == null ? "" : code, invalid ? ", the device is forgotten" : "");
            return invalid ? Result.TOKEN_INVALID : Result.FAILED;
        } catch (RestClientException e) {
            // The message may quote the URL; only the type is kept
            log.warn("Firebase Cloud Messaging cannot be reached: {}", e.getClass().getSimpleName());
            return Result.FAILED;
        }
    }

    /** The notification shown by the system, and the data the app reads when it is tapped. */
    static Map<String, Object> body(String token, PushMessage message) {
        Map<String, Object> body = new LinkedHashMap<>();
        // The Firebase Installation ID of the app (FID): "token" is deprecated in favour of "fid" (API discovery
        // document of fcm.googleapis.com, revision 20261211)
        body.put("fid", token);
        body.put("notification", Map.of("title", message.title(), "body", message.body()));
        body.put("data", message.data());
        body.put("android", Map.of("notification", Map.of("defaultSound", true)));
        body.put("apns", Map.of("payload", Map.of("aps", Map.of("sound", "default"))));
        return body;
    }

    private synchronized String accessToken() {
        Instant now = clock.instant();
        if (accessToken != null && now.isBefore(accessToken.expiresAt().minus(RENEW_BEFORE))) {
            return accessToken.value();
        }
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "urn:ietf:params:oauth:grant-type:jwt-bearer");
        form.add("assertion", assertion(now));
        JsonNode answer;
        try {
            answer = json.readTree(client.post().uri(credentials.tokenUri())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(String.class));
        } catch (RestClientResponseException e) {
            throw new IllegalStateException("Google refused the assertion of the service account: HTTP "
                    + e.getStatusCode().value() + " " + oauthError(e.getResponseBodyAsString()));
        } catch (RestClientException e) {
            throw new IllegalStateException("Google cannot be reached: " + e.getClass().getSimpleName());
        }
        JsonNode value = answer == null ? null : answer.get("access_token");
        if (value == null || !value.isString()) {
            throw new IllegalStateException("No access_token in the answer of Google");
        }
        JsonNode expiresIn = answer.get("expires_in");
        accessToken = new AccessToken(value.asString(),
                now.plusSeconds(expiresIn != null && expiresIn.isNumber() ? expiresIn.asLong() : 3600));
        return accessToken.value();
    }

    private synchronized void forgetAccessToken() {
        accessToken = null;
    }

    private String assertion(Instant now) {
        JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(credentials.clientEmail())
                .audience(credentials.tokenUri().toString())
                .claim("scope", SCOPE)
                .issueTime(Date.from(now))
                .expirationTime(Date.from(now.plus(ASSERTION_LIFETIME)))
                .build();
        JWSHeader.Builder header = new JWSHeader.Builder(JWSAlgorithm.RS256);
        if (credentials.keyId() != null) {
            header.keyID(credentials.keyId());
        }
        SignedJWT jwt = new SignedJWT(header.build(), claims);
        try {
            jwt.sign(new RSASSASigner(credentials.privateKey()));
        } catch (JOSEException e) {
            throw new IllegalStateException("The assertion cannot be signed: " + e.getClass().getSimpleName());
        }
        return jwt.serialize();
    }

    /** The {@code errorCode} of the FcmError detail of an error answer, or {@code null}. */
    private String errorCode(String answer) {
        JsonNode details = error(answer).get("details");
        if (details != null && details.isArray()) {
            for (JsonNode detail : details) {
                JsonNode type = detail.get("@type");
                JsonNode code = detail.get("errorCode");
                if (type != null && FCM_ERROR.equals(type.asString()) && code != null && code.isString()) {
                    return code.asString();
                }
            }
        }
        JsonNode status = error(answer).get("status");
        return status != null && status.isString() ? status.asString() : null;
    }

    /** An {@code INVALID_ARGUMENT} about the device, not about the message (which would be a bug of Soukly). */
    private boolean mentionsToken(String answer) {
        JsonNode message = error(answer).get("message");
        if (message == null || !message.isString()) {
            return false;
        }
        String text = message.asString().toLowerCase(Locale.ROOT);
        return text.contains("registration token") || text.contains("installation id");
    }

    private JsonNode error(String answer) {
        try {
            JsonNode error = answer == null || answer.isBlank() ? null : json.readTree(answer).get("error");
            return error == null || !error.isObject() ? json.createObjectNode() : error;
        } catch (RuntimeException e) {
            return json.createObjectNode();
        }
    }

    private String oauthError(String answer) {
        try {
            JsonNode error = answer == null || answer.isBlank() ? null : json.readTree(answer).get("error");
            return error != null && error.isString() ? error.asString() : "";
        } catch (RuntimeException e) {
            return "";
        }
    }
}
