package com.presty.shared.time;

import com.presty.shared.config.PrestyProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Injectable business clock pinned to Presty's configured timezone (America/Argentina/Buenos_Aires).
 * Use {@link #today()} for due dates and late-fee accrual dates, and {@link #now()} for UTC audit timestamps.
 */
@Component
public class BusinessClock {

    public static final ZoneId BUENOS_AIRES = ZoneId.of("America/Argentina/Buenos_Aires");

    private final Clock clock;

    @Autowired
    public BusinessClock(PrestyProperties properties) {
        this(Clock.system(ZoneId.of(properties.timezone())));
    }

    public BusinessClock(Clock clock) {
        this.clock = Objects.requireNonNull(clock, "Clock must not be null");
    }

    public static BusinessClock fixed(Instant instant, ZoneId zoneId) {
        return new BusinessClock(Clock.fixed(instant, zoneId));
    }

    public static BusinessClock fixedBuenosAires(LocalDate date) {
        Objects.requireNonNull(date, "Date must not be null");
        return fixed(date.atStartOfDay(BUENOS_AIRES).toInstant(), BUENOS_AIRES);
    }

    public LocalDate today() {
        return LocalDate.now(clock);
    }

    public Instant now() {
        return Instant.now(clock);
    }

    public ZoneId zoneId() {
        return clock.getZone();
    }
}
