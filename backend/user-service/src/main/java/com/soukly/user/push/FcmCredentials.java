package com.soukly.user.push;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.interfaces.RSAPrivateKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.util.Base64;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * The service account key of the Firebase project (the JSON file of "Project settings > Service accounts > Generate
 * new private key"): what is needed to ask Google for access tokens. Its content is never logged.
 *
 * @param projectId   the Firebase project, in the URL of the send endpoint
 * @param clientEmail the service account, issuer of the assertions
 * @param keyId       id of the key, in the header of the assertions
 * @param tokenUri    OAuth 2.0 token endpoint of Google
 */
record FcmCredentials(String projectId, String clientEmail, String keyId, RSAPrivateKey privateKey, URI tokenUri) {

    private static final URI DEFAULT_TOKEN_URI = URI.create("https://oauth2.googleapis.com/token");

    static FcmCredentials read(Path file, JsonMapper json) {
        JsonNode key;
        try {
            key = json.readTree(Files.readString(file));
        } catch (IOException | RuntimeException e) {
            // The message may quote the file: only its type is kept
            throw new IllegalStateException("soukly.user.push.credentials-file (FCM_CREDENTIALS_FILE) cannot be read "
                    + "as JSON: " + e.getClass().getSimpleName());
        }
        if (!"service_account".equals(text(key, "type"))) {
            throw new IllegalStateException("FCM_CREDENTIALS_FILE is not the key of a service account");
        }
        String projectId = required(key, "project_id");
        String clientEmail = required(key, "client_email");
        String tokenUri = text(key, "token_uri");
        return new FcmCredentials(projectId, clientEmail, text(key, "private_key_id"),
                privateKey(required(key, "private_key")),
                tokenUri == null ? DEFAULT_TOKEN_URI : URI.create(tokenUri));
    }

    private static RSAPrivateKey privateKey(String pem) {
        try {
            String base64 = pem.replaceAll("-----(BEGIN|END) PRIVATE KEY-----", "").replaceAll("\\s", "");
            return (RSAPrivateKey) KeyFactory.getInstance("RSA")
                    .generatePrivate(new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64)));
        } catch (Exception e) {
            throw new IllegalStateException("FCM_CREDENTIALS_FILE: private_key is not an RSA key in PKCS#8 PEM ("
                    + e.getClass().getSimpleName() + ")");
        }
    }

    private static String required(JsonNode key, String member) {
        String value = text(key, member);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("FCM_CREDENTIALS_FILE: " + member + " is missing");
        }
        return value;
    }

    private static String text(JsonNode key, String member) {
        JsonNode value = key == null ? null : key.get(member);
        return value == null || !value.isString() ? null : value.asString();
    }

    @Override
    public String toString() {
        return "FcmCredentials[projectId=" + projectId + "]";
    }
}
