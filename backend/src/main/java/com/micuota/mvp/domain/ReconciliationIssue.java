package com.micuota.mvp.domain;

/** Motivo por el que un cobro necesita revision. Se guarda como "MOTIVO:idDePago" en reconciliation_detail. */
public enum ReconciliationIssue {
    AMOUNT_MISMATCH(true),
    CURRENCY_MISMATCH(true),
    COLLECTOR_MISMATCH(true),
    DUPLICATE_PAYMENT(true),
    PARTIAL_REFUND(false),
    REFUNDED(false),
    CHARGED_BACK(false);

    // Hay plata recibida sin asignar: sigue pendiente de revision aunque despues entre un pago correcto.
    private final boolean unassignedMoney;

    ReconciliationIssue(boolean unassignedMoney) {
        this.unassignedMoney = unassignedMoney;
    }

    public String detailFor(String paymentId) {
        return name() + ":" + paymentId;
    }

    public static boolean isUnassignedMoney(String detail) {
        return detail != null && valueOf(detail.split(":", 2)[0]).unassignedMoney;
    }
}
