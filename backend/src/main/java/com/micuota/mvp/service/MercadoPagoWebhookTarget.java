package com.micuota.mvp.service;

/** Cobro al que apunta una notificacion y credencial del profesional para consultar el pago. */
public record MercadoPagoWebhookTarget(Long operationId, String externalReference, String accessToken) {
}
