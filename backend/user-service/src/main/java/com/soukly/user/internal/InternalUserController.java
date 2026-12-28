package com.soukly.user.internal;

import java.time.Clock;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.UUID;

import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.soukly.user.account.AccountStatus;
import com.soukly.user.account.UserAccount;
import com.soukly.user.account.UserAccountRepository;
import com.soukly.user.pro.ProService;

/**
 * Seller data read by listing-service for the listing page (CATA-03). Never routed by the gateway, and protected by
 * {@link InternalTokenFilter}. Only active accounts are answered; any other id is {@code 404}.
 */
@RestController
@RequestMapping("/internal/users/{id}")
class InternalUserController {

    /** The months of "member since" are those of Tunisia. */
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final UserAccountRepository accounts;
    private final ProService pros;

    private final Clock clock;

    InternalUserController(UserAccountRepository accounts, ProService pros, Clock clock) {
        this.clock = clock;
        this.accounts = accounts;
        this.pros = pros;
    }

    /** What the listing page shows of its seller, and the chat of its members; cached by the callers. */
    @GetMapping("/public-profile")
    @Transactional(readOnly = true)
    ResponseEntity<PublicProfile> publicProfile(@PathVariable String id) {
        UserAccount account = active(id);
        return ResponseEntity.ok().cacheControl(CacheControl.noCache())
                .body(new PublicProfile(account.displayName(),
                        YearMonth.from(account.createdAt().atZone(TUNIS)).toString(),
                        pros.shopLogoUrl(account.id()).orElse(null), account.phoneVerified()));
    }

    /** The phone number, for {@code POST /listings/{id}/contact} only; never stored by a cache. */
    @GetMapping("/contact")
    @Transactional(readOnly = true)
    ResponseEntity<Contact> contact(@PathVariable String id) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Contact(active(id).phoneE164()));
    }

    private UserAccount active(String id) {
        UUID userId;
        try {
            userId = UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw new UserNotFoundException();
        }
        // A suspended account (ADM-02) is not active for the other services: its listings answer 410, its name is
        // "no longer available" in the chat and its number is never revealed.
        return accounts.findById(userId).filter(account -> account.status() == AccountStatus.ACTIVE)
                .filter(account -> !account.suspendedAt(clock.instant()))
                .orElseThrow(UserNotFoundException::new);
    }

    /**
     * @param memberSince month of the registration, {@code 2026-03}
     * @param photoUrl      logo of the open shop of a pro, null otherwise (members have no profile photo)
     * @param phoneVerified the number is verified by a one-time code (VER-01), shown as "Phone verified"
     */
    record PublicProfile(String displayName, String memberSince, String photoUrl, boolean phoneVerified) {
    }

    /** @param phone E.164, {@code +21620123456} */
    record Contact(String phone) {
    }
}
