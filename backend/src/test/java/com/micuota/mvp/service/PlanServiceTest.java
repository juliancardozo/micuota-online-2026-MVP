package com.micuota.mvp.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class PlanServiceTest {

    @Test
    void theMonthStartsAtMidnightInMontevideo() {
        // 1/1 a las 02:00 UTC todavia es 31/12 a las 23:00 en Montevideo.
        assertThat(PlanService.monthStart(Instant.parse("2027-01-01T02:00:00Z").atZone(ZoneOffset.UTC)).toInstant())
            .isEqualTo(OffsetDateTime.parse("2026-12-01T00:00:00-03:00").toInstant());
        assertThat(PlanService.monthStart(Instant.parse("2027-01-01T03:00:00Z").atZone(ZoneOffset.UTC)).toInstant())
            .isEqualTo(OffsetDateTime.parse("2027-01-01T00:00:00-03:00").toInstant());
    }
}
