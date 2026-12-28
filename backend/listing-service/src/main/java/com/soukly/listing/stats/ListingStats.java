package com.soukly.listing.stats;

import java.util.List;

import com.soukly.common.stats.DayCount;

/**
 * Figures of listing-service for the owner dashboard, over the asked period.
 *
 * @param period         {@code today}, {@code 7d}, {@code 30d} or {@code all}
 * @param posted         new listings: published for the first time in the period
 * @param previousPosted listings published in the period of the same length just before; {@code null} for all time
 * @param postedPerDay   listings published on each day of the period, oldest first; empty for all time
 * @param renewed        listings renewed in the period (their last renewal; counted since this figure exists)
 * @param houseShared    new listings of the period that also go to the Facebook and Instagram pages of Soukly
 * @param live           listings online now
 * @param expiringSoon   listings online now that expire in the next 7 days
 * @param categories     listings published in the period by top-level category code, most first
 * @param governorates   listings published in the period by governorate code, the 5 first
 * @param views          views of listing pages in the period, counted since this figure exists
 * @param previousViews  views in the period of the same length just before; {@code null} for all time
 * @param openReports    listings with at least one open report now (ADM-01), whatever the period
 */
public record ListingStats(String period, long posted, Long previousPosted, List<DayCount> postedPerDay,
        long renewed, long houseShared, long live,
        long expiringSoon, List<CodeCount> categories, List<CodeCount> governorates, long views, Long previousViews,
        long openReports) {

    public record CodeCount(String code, long count) {
    }
}
