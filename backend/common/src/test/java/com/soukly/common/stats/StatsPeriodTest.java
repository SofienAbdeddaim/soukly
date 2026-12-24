package com.soukly.common.stats;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

class StatsPeriodTest {

    // 23:30 UTC on Dec 24 is already Dec 25 in Tunis (UTC+1)
    private final Clock clock = Clock.fixed(Instant.parse("2026-12-24T23:30:00Z"), ZoneOffset.UTC);

    @Test
    void readsTheQueryParameter() {
        assertThat(StatsPeriod.fromCode("7d")).contains(StatsPeriod.LAST_7_DAYS);
        assertThat(StatsPeriod.fromCode(" TODAY ")).contains(StatsPeriod.TODAY);
        assertThat(StatsPeriod.fromCode("all")).contains(StatsPeriod.ALL);
        assertThat(StatsPeriod.fromCode("year")).isEmpty();
        assertThat(StatsPeriod.fromCode(null)).isEmpty();
        assertThat(StatsPeriod.ofParameter(null)).isEqualTo(StatsPeriod.LAST_7_DAYS);
        assertThatThrownBy(() -> StatsPeriod.ofParameter("year")).isInstanceOf(ResponseStatusException.class);
    }

    @Test
    void daysAreTunisianDays() {
        assertThat(StatsPeriod.TODAY.start(clock)).contains(Instant.parse("2026-12-24T23:00:00Z"));
        assertThat(StatsPeriod.TODAY.previousStart(clock)).contains(Instant.parse("2026-12-23T23:00:00Z"));
        assertThat(StatsPeriod.LAST_7_DAYS.daysOf(clock)).hasSize(7)
                .startsWith(LocalDate.parse("2026-12-19"))
                .endsWith(LocalDate.parse("2026-12-25"));
        assertThat(StatsPeriod.LAST_7_DAYS.previousStart(clock)).contains(Instant.parse("2026-12-11T23:00:00Z"));
    }

    @Test
    void allTimeHasNoStartAndNoDays() {
        assertThat(StatsPeriod.ALL.start(clock)).isEmpty();
        assertThat(StatsPeriod.ALL.previousStart(clock)).isEmpty();
        assertThat(StatsPeriod.ALL.daysOf(clock)).isEmpty();
    }

    @Test
    void fillsTheDaysWithoutCount() {
        var days = StatsPeriod.LAST_7_DAYS.daysOf(clock);
        assertThat(DayCount.fill(days, Map.of(LocalDate.parse("2026-12-20"), 4L)))
                .extracting(DayCount::count).containsExactly(0L, 4L, 0L, 0L, 0L, 0L, 0L);
    }
}
