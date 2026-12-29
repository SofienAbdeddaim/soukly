package com.soukly.user.phone;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Optional;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.MessageSource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Webhook of the WhatsApp Cloud API ({@code /api/users/whatsapp/webhook}, public): the messages members send to the
 * Soukly number to verify theirs. Meta checks the address once with a {@code GET} (verify token), then signs every
 * {@code POST} with the app secret ({@code X-Hub-Signature-256}). A signed call is always answered {@code 200}, or
 * Meta would deliver it again and again; a message that cannot be used is logged and dropped.
 */
@RestController
@RequestMapping("/users/whatsapp/webhook")
class WhatsAppWebhookController {

    private static final Logger log = LoggerFactory.getLogger(WhatsAppWebhookController.class);
    private static final String SIGNATURE_PREFIX = "sha256=";

    private final WhatsAppLinkService links;
    private final WhatsAppReplier replier;
    private final MessageSource messages;
    private final WhatsAppLinkSettings settings;
    private final JsonMapper json;

    WhatsAppWebhookController(WhatsAppLinkService links, WhatsAppReplier replier,
            @Qualifier("otpMessages") MessageSource messages, WhatsAppLinkSettings settings, JsonMapper json) {
        this.links = links;
        this.replier = replier;
        this.messages = messages;
        this.settings = settings;
        this.json = json;
    }

    /** The check of Meta when the webhook is saved: the challenge back, as plain text. */
    @GetMapping
    ResponseEntity<String> subscribe(@RequestParam(name = "hub.mode", required = false) String mode,
            @RequestParam(name = "hub.verify_token", required = false) String token,
            @RequestParam(name = "hub.challenge", required = false) String challenge) {
        OtpProperties.WhatsAppLink current = settings.current();
        if (!current.configured()) {
            return ResponseEntity.notFound().build();
        }
        if (!"subscribe".equals(mode) || token == null || challenge == null || !MessageDigest.isEqual(
                token.getBytes(StandardCharsets.UTF_8), current.verifyToken().getBytes(StandardCharsets.UTF_8))) {
            log.warn("WhatsApp webhook subscription refused: wrong verify token");
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        log.info("WhatsApp webhook subscribed");
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(challenge);
    }

    @PostMapping
    ResponseEntity<Void> receive(@RequestBody(required = false) byte[] body,
            @RequestHeader(name = "X-Hub-Signature-256", required = false) String signature) {
        OtpProperties.WhatsAppLink current = settings.current();
        if (!current.configured()) {
            return ResponseEntity.notFound().build();
        }
        byte[] payload = body == null ? new byte[0] : body;
        if (!signed(payload, signature, current.appSecret())) {
            log.warn("WhatsApp webhook call refused: bad signature");
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        JsonNode root;
        try {
            root = json.readTree(payload);
        } catch (JacksonException e) {
            log.warn("WhatsApp webhook call that is not JSON, dropped");
            return ResponseEntity.ok().build();
        }
        for (JsonNode entry : root.path("entry")) {
            for (JsonNode change : entry.path("changes")) {
                if (!"messages".equals(change.path("field").asString(""))) {
                    continue;
                }
                for (JsonNode message : change.path("value").path("messages")) {
                    handle(message);
                }
            }
        }
        return ResponseEntity.ok().build();
    }

    private void handle(JsonNode message) {
        if (!"text".equals(message.path("type").asString(""))) {
            return;
        }
        try {
            Optional<WhatsAppLinkService.Reply> reply = links.receive(message.path("from").asString(null),
                    message.path("text").path("body").asString(null));
            if (reply.isPresent() && settings.current().reply()) {
                WhatsAppLinkService.Reply answer = reply.get();
                Locale locale = answer.language() == null ? Locale.ROOT : answer.language().locale();
                replier.reply(answer.phoneE164(), messages.getMessage(answer.messageKey(), null, locale));
            }
        } catch (RuntimeException e) {
            log.warn("WhatsApp message dropped: {}", e.getClass().getSimpleName());
        }
    }

    /** HMAC-SHA256 of the raw body with the app secret, compared in constant time. */
    static boolean signed(byte[] payload, String signature, String appSecret) {
        if (signature == null || !signature.startsWith(SIGNATURE_PREFIX)) {
            return false;
        }
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] expected = HexFormat.of().formatHex(mac.doFinal(payload)).getBytes(StandardCharsets.US_ASCII);
            byte[] given = signature.substring(SIGNATURE_PREFIX.length()).toLowerCase(Locale.ROOT)
                    .getBytes(StandardCharsets.US_ASCII);
            return MessageDigest.isEqual(expected, given);
        } catch (NoSuchAlgorithmException | InvalidKeyException e) {
            throw new IllegalStateException(e);
        }
    }
}
