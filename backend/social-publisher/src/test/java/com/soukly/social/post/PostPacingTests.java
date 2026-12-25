package com.soukly.social.post;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.soukly.social.connection.Network;
import com.soukly.social.support.IntegrationTest;

import tools.jackson.databind.json.JsonMapper;

/**
 * The posts of one seller on one network are spaced by {@code soukly.social.posts.pacing.per-seller} (PRO-02): the
 * listings of an import published together go out one by one, at most one every 2 minutes per network.
 */
class PostPacingTests extends IntegrationTest {

    private static final Duration PER_SELLER = Duration.ofMinutes(2);

    @Autowired
    private JsonMapper json;

    @Autowired
    private PlatformTransactionManager transactions;

    @Test
    void thePostsOfASellerAreTwoMinutesApartPerNetwork() {
        SocialPostRepository posts = new SocialPostRepository(jdbc, json, clock, PostChannel.SELLER, PER_SELLER);
        UUID seller = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Instant now = clock.instant();
        List<UUID> listings = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        TransactionTemplate transaction = new TransactionTemplate(transactions);
        transaction.executeWithoutResult(status -> {
            for (UUID listing : listings) {
                posts.create(listing, seller, Network.FACEBOOK, content(), PostStatus.PENDING, null, "req");
                posts.create(listing, seller, Network.INSTAGRAM, content(), PostStatus.PENDING, null, "req");
            }
            posts.create(UUID.randomUUID(), other, Network.FACEBOOK, content(), PostStatus.PENDING, null, "req");
        });

        assertThat(dueTimes(seller, "FACEBOOK")).containsExactly(now, now.plus(PER_SELLER),
                now.plus(PER_SELLER.multipliedBy(2)));
        assertThat(dueTimes(seller, "INSTAGRAM")).containsExactly(now, now.plus(PER_SELLER),
                now.plus(PER_SELLER.multipliedBy(2)));
        // Another seller is not held back
        assertThat(dueTimes(other, "FACEBOOK")).containsExactly(now);
    }

    private List<Instant> dueTimes(UUID seller, String network) {
        return jdbc.queryForList("""
                SELECT next_attempt_at FROM social_posts WHERE user_id = ? AND network = ?
                ORDER BY next_attempt_at""", Timestamp.class, seller, network).stream()
                .map(Timestamp::toInstant).toList();
    }

    private static PostContent content() {
        return new PostContent("Table en chêne", "Table en chêne massif, très bon état.", "home.furniture", "FIXED",
                450L, true, "sfax", "sfax.sfax-ville", List.of(URI.create("https://photos.example.test/a.webp")),
                URI.create("https://soukly.example.test/fr/listings/1"), "fr", "AB12CD");
    }
}
