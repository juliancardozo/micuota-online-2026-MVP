package com.micuota.mvp.service;

import java.time.LocalDate;
import java.util.List;

/** Cuentas agrupadas por el mes en que se crearon. secondMonth se mide solo sobre secondMonthEligible. */
public record FunnelView(LocalDate measuringSince, Row total, List<Row> byMonth, List<Row> bySource) {

    public record Row(
        String label,
        long visits,
        long accounts,
        long sent,
        long paid,
        long secondMonthEligible,
        long secondMonth
    ) {
    }
}
