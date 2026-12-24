package com.soukly.user.owner;

import java.util.List;

import com.soukly.common.stats.DayCount;

/**
 * Figures of user-service for the owner dashboard, over the asked period.
 *
 * @param period   {@code today}, {@code 7d}, {@code 30d} or {@code all}
 * @param accounts the accounts
 * @param visitors the distinct visitors of the site and of the app
 * @param online   the visitors online now, whatever the period
 * @param app      the app installs that opened the app at least once
 */
public record OwnerStats(String period, Accounts accounts, Visitors visitors, Online online, App app) {

    /**
     * @param total           active accounts (email verified) now
     * @param created         accounts created in the period
     * @param previousCreated accounts created in the period of the same length just before; {@code null} for all time
     */
    public record Accounts(long total, long created, Long previousCreated) {
    }

    /**
     * @param total         distinct visitors in the period
     * @param previousTotal distinct visitors in the period of the same length just before; {@code null} for all time
     * @param perDay        distinct visitors of each day of the period, oldest first; empty for all time
     * @param web           visitors on the web site
     * @param app           visitors in the app
     * @param mobile        visitors on a phone or a tablet (web or app)
     * @param desktop       visitors on a computer
     * @param sources       where the visitors came from, by source ({@code direct}, {@code facebook}...)
     */
    public record Visitors(long total, Long previousTotal, List<DayCount> perDay, long web, long app, long mobile,
            long desktop, List<SourceCount> sources) {
    }

    public record SourceCount(String source, long count) {
    }

    public record Online(long total, long web, long app) {
    }

    /**
     * @param devices    app installs seen in the last 13 months
     * @param newDevices app installs seen for the first time in the period
     */
    public record App(long devices, long newDevices) {
    }
}
