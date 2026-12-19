package com.micuota.mvp.service;

import com.micuota.mvp.domain.OperationStatus;
import com.micuota.mvp.repository.PaymentOperationRepository;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Precio fijo: gratis hasta cierta cantidad de cobros pagados por mes, con cualquier medio, y despues una cuota mensual. */
@Service
public class PlanService {

    private static final ZoneId ZONE = ZoneId.of("America/Montevideo");

    private final PaymentOperationRepository paymentOperationRepository;
    private final int freePerMonth;
    private final BigDecimal monthlyPrice;
    private final String currency;

    public PlanService(
        PaymentOperationRepository paymentOperationRepository,
        @Value("${app.plan.free-paid-charges:10}") int freePerMonth,
        @Value("${app.plan.monthly-price:590}") BigDecimal monthlyPrice,
        @Value("${app.plan.currency:UYU}") String currency
    ) {
        this.paymentOperationRepository = paymentOperationRepository;
        this.freePerMonth = freePerMonth;
        this.monthlyPrice = monthlyPrice;
        this.currency = currency;
    }

    @Transactional(readOnly = true)
    public PlanUsageView usage(Long tenantId) {
        return toView(paidThisMonthByTenant().getOrDefault(tenantId, 0L));
    }

    @Transactional(readOnly = true)
    public Map<Long, Long> paidThisMonthByTenant() {
        OffsetDateTime from = monthStart(ZonedDateTime.now(ZONE));
        Map<Long, Long> counts = new HashMap<>();
        for (Object[] row : paymentOperationRepository.countPaidByTenantSince(OperationStatus.SUCCESS, from)) {
            counts.put((Long) row[0], ((Number) row[1]).longValue());
        }
        return counts;
    }

    PlanUsageView toView(long paidThisMonth) {
        return new PlanUsageView(paidThisMonth, freePerMonth, monthlyPrice, currency, paidThisMonth > freePerMonth);
    }

    static OffsetDateTime monthStart(ZonedDateTime now) {
        return now.withZoneSameInstant(ZONE).withDayOfMonth(1).truncatedTo(ChronoUnit.DAYS).toOffsetDateTime();
    }
}
