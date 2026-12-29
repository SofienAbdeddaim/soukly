package com.soukly.user.phone;

import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** Phone verification of the signed-in account (VER-01), under {@code /api/users/me/phone/**} at the gateway. */
@RestController
@RequestMapping("/users/me/phone/verification")
class PhoneVerificationController {

    private final PhoneVerificationService verifications;
    private final WhatsAppLinkService links;

    PhoneVerificationController(PhoneVerificationService verifications, WhatsAppLinkService links) {
        this.verifications = verifications;
        this.links = links;
    }

    @GetMapping
    ResponseEntity<PhoneVerificationResponses.Status> status(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(verifications.status(userId(jwt)));
    }

    /** {@code 202}: the code is on its way. Body optional: {@code {"phone": "+216…", "channel": "SMS"}}. */
    @PostMapping
    ResponseEntity<PhoneVerificationResponses.Status> send(@AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) SendRequest body) {
        SendRequest request = body == null ? new SendRequest(null, null) : body;
        return ResponseEntity.accepted().cacheControl(CacheControl.noStore())
                .body(verifications.send(userId(jwt), request.phone(), request.channel()));
    }

    /**
     * A code to send by WhatsApp message to the Soukly number, the free way ({@code link} of the answer). Body
     * optional: {@code {"phone": "+216…"}} for a change of number. The page then reads the status until the number is
     * verified.
     */
    @PostMapping("/whatsapp")
    ResponseEntity<PhoneVerificationResponses.Status> whatsapp(@AuthenticationPrincipal Jwt jwt,
            @RequestBody(required = false) SendRequest body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(links.start(userId(jwt), body == null ? null : body.phone()));
    }

    @PostMapping("/confirm")
    ResponseEntity<PhoneVerificationResponses.Status> confirm(@AuthenticationPrincipal Jwt jwt,
            @RequestBody ConfirmRequest body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(verifications.confirm(userId(jwt), body == null ? null : body.code()));
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }

    record SendRequest(String phone, String channel) {

        @Override
        public String toString() {
            return "SendRequest[]";
        }
    }

    record ConfirmRequest(String code) {

        @Override
        public String toString() {
            return "ConfirmRequest[]";
        }
    }
}
