package com.presty.shared.time;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class BusinessClockTest {

    @Test
    void resolvesCalendarDateInBuenosAiresAroundUtcMidnight() {
        // 2026-12-16 01:30 UTC is still 2026-12-15 22:30 in America/Argentina/Buenos_Aires (UTC-3)
        Instant utcAfterMidnight = Instant.parse("2026-12-16T01:30:00Z");
        BusinessClock clock = BusinessClock.fixed(utcAfterMidnight, BusinessClock.BUENOS_AIRES);

        assertThat(clock.today()).isEqualTo(LocalDate.of(2026, 12, 15));
        assertThat(clock.now()).isEqualTo(utcAfterMidnight);
        assertThat(clock.zoneId()).isEqualTo(BusinessClock.BUENOS_AIRES);
    }

    @Test
    void fixedBuenosAiresFactoryAnchorsAtStartOfLocalDay() {
        LocalDate expectedDate = LocalDate.of(2026, 12, 20);
        BusinessClock clock = BusinessClock.fixedBuenosAires(expectedDate);

        assertThat(clock.today()).isEqualTo(expectedDate);
        assertThat(clock.now()).isEqualTo(Instant.parse("2026-12-20T03:00:00Z"));
    }
}
