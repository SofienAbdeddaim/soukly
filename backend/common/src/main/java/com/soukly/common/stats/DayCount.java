package com.soukly.common.stats;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** A count for one day of the owner dashboard. */
public record DayCount(LocalDate day, long count) {

    /** One entry per day of {@code days}, zero for a day without any count. */
    public static List<DayCount> fill(List<LocalDate> days, Map<LocalDate, Long> counts) {
        return days.stream().map(day -> new DayCount(day, counts.getOrDefault(day, 0L))).toList();
    }
}
