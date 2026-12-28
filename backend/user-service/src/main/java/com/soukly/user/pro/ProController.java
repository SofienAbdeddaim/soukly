package com.soukly.user.pro;

import java.time.Duration;
import java.util.UUID;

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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Pro profiles (PRO-01), exposed by the gateway under {@code /api/users/**}: the pro form of the signed-in account,
 * the public shop pages and invite checks, and the "Pros" tab of the owners ({@code /users/admin/**}, {@code OWNER}
 * role checked by the security configuration).
 */
@RestController
class ProController {

    private final ProService pros;
    private final ProAdminService admin;

    ProController(ProService pros, ProAdminService admin) {
        this.pros = pros;
        this.admin = admin;
    }

    @GetMapping("/users/me/pro")
    ResponseEntity<ProResponses.Own> get(@AuthenticationPrincipal Jwt jwt) {
        return noStore(pros.get(userId(jwt)));
    }

    @PutMapping("/users/me/pro")
    ResponseEntity<ProResponses.Own> save(@AuthenticationPrincipal Jwt jwt, @RequestBody ProRequests.Save body) {
        return noStore(pros.save(userId(jwt), body));
    }

    /** Back to a private account. */
    @DeleteMapping("/users/me/pro")
    ResponseEntity<Void> close(@AuthenticationPrincipal Jwt jwt) {
        pros.close(userId(jwt));
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/users/me/pro/badge-request")
    ResponseEntity<ProResponses.Own> requestBadge(@AuthenticationPrincipal Jwt jwt) {
        return noStore(pros.requestBadge(userId(jwt)));
    }

    /** Public: the shop page. Short cache, so that a new badge or name shows within a minute. */
    @GetMapping("/users/pros/{slug}")
    ResponseEntity<ProResponses.Public> shop(@PathVariable String slug) {
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(Duration.ofSeconds(60)).cachePublic())
                .body(pros.shop(slug));
    }

    /** Public: whether an invite link can still be used. */
    @GetMapping("/users/pro-invites/{code}")
    ResponseEntity<ProResponses.InviteCheck> checkInvite(@PathVariable String code) {
        return noStore(pros.checkInvite(code));
    }

    @GetMapping("/users/admin/pros")
    ResponseEntity<ProResponses.AdminList> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) String approval) {
        return noStore(admin.list(status, approval));
    }

    @PostMapping("/users/admin/pros/{id}/profile/approve")
    ResponseEntity<ProResponses.Admin> approveProfile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return noStore(admin.approveProfile(userId(jwt), id));
    }

    @PostMapping("/users/admin/pros/{id}/profile/decline")
    ResponseEntity<ProResponses.Admin> declineProfile(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestBody ProRequests.Decision body) {
        return noStore(admin.declineProfile(userId(jwt), id, body));
    }

    @PostMapping("/users/admin/pros/{id}/approve")
    ResponseEntity<ProResponses.Admin> approve(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id) {
        return noStore(admin.approve(userId(jwt), id));
    }

    @PostMapping("/users/admin/pros/{id}/refuse")
    ResponseEntity<ProResponses.Admin> refuse(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestBody ProRequests.Decision body) {
        return noStore(admin.refuse(userId(jwt), id, body));
    }

    @PostMapping("/users/admin/pros/{id}/withdraw")
    ResponseEntity<ProResponses.Admin> withdraw(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID id,
            @RequestBody ProRequests.Decision body) {
        return noStore(admin.withdraw(userId(jwt), id, body));
    }

    @PostMapping("/users/admin/pro-invites")
    ResponseEntity<ProResponses.Invite> invite(@AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.status(201).cacheControl(CacheControl.noStore()).body(admin.invite(userId(jwt)));
    }

    private static <T> ResponseEntity<T> noStore(T body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(body);
    }

    private static UUID userId(Jwt jwt) {
        return UUID.fromString(jwt.getSubject());
    }
}
