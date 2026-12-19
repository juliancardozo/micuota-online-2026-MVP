package com.micuota.mvp.service;

import java.math.BigDecimal;

/** Uso del plan en el mes calendario. Pasarse del limite gratis no frena ningun cobro. */
public record PlanUsageView(
    long paidThisMonth,
    int freePerMonth,
    BigDecimal monthlyPrice,
    String currency,
    boolean overFree
) {
}
