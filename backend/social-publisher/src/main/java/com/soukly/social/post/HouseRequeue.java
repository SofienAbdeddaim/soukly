package com.soukly.social.post;

import java.time.Clock;
import java.util.Set;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import com.soukly.social.connection.Network;

/**
 * A house post (SOC-07) is decided when the listing is published: when Soukly's account is not connected to the
 * network at that moment, or must reconnect, the post is {@code SKIPPED}. Once that account connects the network
 * again, those posts go back to the queue, for the listings of the last {@code max-age} (older ones would be skipped
 * as {@code stale} anyway). The members' own posts have "Publish them now" for that (SOC-06).
 */
@Service
public class HouseRequeue {

    private static final Logger log = LoggerFactory.getLogger(HouseRequeue.class);

    /** The reasons that a connection of Soukly's account fixes. */
    static final Set<String> CODES = Set.of(ListingPosts.NOT_CONNECTED, ListingPosts.NEEDS_RECONNECT,
            GraphFailure.PERMISSION);

    private final SocialPostRepository housePosts;
    private final HouseProperties house;
    private final Clock clock;

    HouseRequeue(@Qualifier(PostChannelsConfig.HOUSE) SocialPostRepository housePosts, HouseProperties house,
            Clock clock) {
        this.housePosts = housePosts;
        this.house = house;
        this.clock = clock;
    }

    /** A member connected this network: when it is Soukly's account, its blocked posts are published after all. */
    public void connected(UUID userId, Network network) {
        if (!house.enabled() || !house.userId().equals(userId)) {
            return;
        }
        int requeued = housePosts.requeueBlocked(network, CODES, clock.instant().minus(house.maxAge()));
        if (requeued > 0) {
            log.info("{} blocked {} post(s) of Soukly's account back in the queue", requeued, network.displayName());
        }
    }
}
