package com.soukly.social.stats;

/**
 * Figures of social-publisher for the owner dashboard, over the asked period: the posts of the sellers on their own
 * Facebook Page or Instagram account, and the posts on the pages of Soukly (SOC-07).
 *
 * @param period {@code today}, {@code 7d}, {@code 30d} or {@code all}
 */
public record SocialStats(String period, Network sellers, Network house) {

    public record Network(Posts facebook, Posts instagram) {
    }

    /**
     * @param published posts published in the period
     * @param failed    posts that failed for good in the period
     */
    public record Posts(long published, long failed) {
    }
}
