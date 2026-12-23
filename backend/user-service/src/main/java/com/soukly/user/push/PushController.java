package com.soukly.user.push;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.internal.UserNotFoundException;
import com.soukly.user.registration.FieldError;
import com.soukly.user.registration.InvalidRequestException;

/**
 * Devices and notification settings of the signed-in account (MOB-06), exposed by the gateway under
 * {@code /api/users/me/**}. The app records its device after every sign-in and start with a session, and forgets it
 * before it signs out.
 */
@RestController
@RequestMapping("/users/me")
class PushController {

    /** Firebase Installation IDs, or FCM registration tokens: letters, digits and {@code - _ : .}, no spaces. */
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_:.\\-]{1,4096}");
    private static final Pattern APP_VERSION = Pattern.compile("[0-9A-Za-z.+\\-]{1,32}");

    private final PushDevices devices;
    private final PushPreferences preferences;
    private final UserAccountRepository users;

    PushController(PushDevices devices, PushPreferences preferences, UserAccountRepository users) {
        this.devices = devices;
        this.preferences = preferences;
        this.users = users;
    }

    record DeviceRequest(String token, String platform, String appVersion) {
    }

    record DeviceResponse(UUID id) {
    }

    /** {@code newMessage} and {@code newMessageEmail} (CHAT-03) are optional: left out, they keep their value. */
    record SettingsRequest(Boolean listingExpiring, Boolean postPublished, Boolean postFailed, Boolean newMessage,
            Boolean newMessageEmail) {
    }

    @PostMapping("/devices")
    ResponseEntity<DeviceResponse> register(@AuthenticationPrincipal Jwt jwt, @RequestBody DeviceRequest body) {
        UUID userId = activeAccount(jwt);
        List<FieldError> errors = new ArrayList<>();
        if (body.token() == null || !TOKEN.matcher(body.token()).matches()) {
            errors.add(new FieldError("token", "invalid"));
        }
        PushPlatform platform = PushPlatform.of(body.platform());
        if (platform == null) {
            errors.add(new FieldError("platform", "invalid"));
        }
        if (body.appVersion() != null && !APP_VERSION.matcher(body.appVersion()).matches()) {
            errors.add(new FieldError("appVersion", "invalid"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        UUID id = devices.register(userId, body.token(), platform, body.appVersion());
        return ResponseEntity.created(URI.create("/api/users/me/devices/" + id)).cacheControl(CacheControl.noStore())
                .body(new DeviceResponse(id));
    }

    /** Idempotent: a device already forgotten, or of another account, answers 204 too. */
    @DeleteMapping("/devices/{id}")
    ResponseEntity<Void> forget(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        devices.delete(UUID.fromString(jwt.getSubject()), id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/notifications")
    ResponseEntity<PushSettings> settings(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(preferences.of(activeAccount(jwt)));
    }

    @PutMapping("/notifications")
    ResponseEntity<PushSettings> update(@AuthenticationPrincipal Jwt jwt, @RequestBody SettingsRequest body) {
        UUID userId = activeAccount(jwt);
        List<FieldError> errors = new ArrayList<>();
        if (body.listingExpiring() == null) {
            errors.add(new FieldError("listingExpiring", "required"));
        }
        if (body.postPublished() == null) {
            errors.add(new FieldError("postPublished", "required"));
        }
        if (body.postFailed() == null) {
            errors.add(new FieldError("postFailed", "required"));
        }
        if (!errors.isEmpty()) {
            throw new InvalidRequestException(errors);
        }
        PushSettings current = preferences.of(userId);
        PushSettings settings = new PushSettings(body.listingExpiring(), body.postPublished(), body.postFailed(),
                body.newMessage() == null ? current.newMessage() : body.newMessage(),
                body.newMessageEmail() == null ? current.newMessageEmail() : body.newMessageEmail());
        preferences.save(userId, settings);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(settings);
    }

    private UUID activeAccount(Jwt jwt) {
        UUID userId = UUID.fromString(jwt.getSubject());
        users.findById(userId).filter(account -> account.status() == AccountStatus.ACTIVE)
                .orElseThrow(UserNotFoundException::new);
        return userId;
    }
}
