package com.soukly.common.stats;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * Period of the owner dashboard, in Tunisian days: today since midnight in Tunis, the last 7 or 30 days (today
 * included), or all time. Each service counts its own figures over the same period.
 */
public enum StatsPeriod {

    TODAY("today", 1),
    LAST_7_DAYS("7d", 7),
    LAST_30_DAYS("30d", 30),
    ALL("all", 0);

    /** Days of the dashboard are the days of Tunisia. */
    public static final ZoneId ZONE = ZoneId.of("Africa/Tunis");

    private final String code;
    private final int days;

    StatsPeriod(String code, int days) {
        this.code = code;
        this.days = days;
    }

    /** The {@code period} query parameter: {@code today}, {@code 7d}, {@code 30d} or {@code all}. */
    public static Optional<StatsPeriod> fromCode(String code) {
        if (code == null) {
            return Optional.empty();
        }
        String wanted = code.trim().toLowerCase(Locale.ROOT);
        for (StatsPeriod period : values()) {
            if (period.code.equals(wanted)) {
                return Optional.of(period);
            }
        }
        return Optional.empty();
    }

    /**
     * The {@code period} query parameter of a dashboard endpoint: the last 7 days when absent, a {@code 400} problem
     * when unknown.
     */
    public static StatsPeriod ofParameter(String code) {
        if (code == null || code.isBlank()) {
            return LAST_7_DAYS;
        }
        return fromCode(code).orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "The period must be today, 7d, 30d or all."));
    }

    public String code() {
        return code;
    }

    /** First day of the period, or empty for all time. */
    public Optional<LocalDate> firstDay(Clock clock) {
        if (this == ALL) {
            return Optional.empty();
        }
        return Optional.of(today(clock).minusDays(days - 1L));
    }

    /** Start of the period (midnight in Tunis of its first day), or empty for all time. */
    public Optional<Instant> start(Clock clock) {
        return firstDay(clock).map(day -> day.atStartOfDay(ZONE).toInstant());
    }

    /**
     * Start of the period of the same length just before this one, for the comparison of the tiles; empty for all
     * time.
     */
    public Optional<Instant> previousStart(Clock clock) {
        return firstDay(clock).map(day -> day.minusDays(days).atStartOfDay(ZONE).toInstant());
    }

    /** Each day of the period, oldest first; empty for all time. */
    public List<LocalDate> daysOf(Clock clock) {
        List<LocalDate> result = new ArrayList<>();
        firstDay(clock).ifPresent(first -> {
            for (int i = 0; i < days; i++) {
                result.add(first.plusDays(i));
            }
        });
        return result;
    }

    public static LocalDate today(Clock clock) {
        return LocalDate.ofInstant(clock.instant(), ZONE);
    }
}
