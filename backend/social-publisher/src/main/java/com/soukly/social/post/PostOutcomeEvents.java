package com.soukly.social.post;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Component;

import com.soukly.common.event.SocialEventEnvelope;
import com.soukly.common.event.SocialEvents;
import com.soukly.common.event.SocialPostFailedData;
import com.soukly.common.event.SocialPostPublishedData;
import com.soukly.social.connection.Network;
import com.soukly.social.outbox.Outbox;

/**
 * Writes {@code social.post.published} and {@code social.post.failed} (MOB-06) to the outbox, in the transaction that
 * changes the status of the post: user-service tells the seller by a push notification. Only for the posts on the
 * seller's own accounts: the posts on Soukly's Page and Instagram account (SOC-07) are not the seller's to follow.
 * No personal data: the listing, its title and the network.
 */
@Component
class PostOutcomeEvents {

    private final Outbox outbox;
    private final Clock clock;

    PostOutcomeEvents(Outbox outbox, Clock clock) {
        this.outbox = outbox;
        this.clock = clock;
    }

    void published(PostChannel channel, SocialPost post, Network network) {
        if (channel != PostChannel.SELLER) {
            return;
        }
        outbox.write(new SocialEventEnvelope<>(UUID.randomUUID(), SocialEvents.POST_PUBLISHED,
                SocialEvents.SCHEMA_VERSION, clock.instant(), post.userId(),
                new SocialPostPublishedData(post.listingId(), network.name(), post.content().title())));
    }

    void failed(PostChannel channel, SocialPost post, Network network, String reason) {
        if (channel != PostChannel.SELLER) {
            return;
        }
        outbox.write(new SocialEventEnvelope<>(UUID.randomUUID(), SocialEvents.POST_FAILED,
                SocialEvents.SCHEMA_VERSION, clock.instant(), post.userId(),
                new SocialPostFailedData(post.listingId(), network.name(), post.content().title(), reason)));
    }
}
