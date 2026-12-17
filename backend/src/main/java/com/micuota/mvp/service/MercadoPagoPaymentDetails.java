package com.micuota.mvp.service;

import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.format.DateTimeParseException;

/**
 * Datos reales de un pago de Mercado Pago tomados de {@code GET /v1/payments/{id}}.
 *
 * @param paymentId            {@code id} del pago en Mercado Pago.
 * @param feeAmount            suma de {@code fee_details[].amount} que paga el vendedor (se excluyen los de {@code fee_payer = payer});
 *                             incluye la comision de MiCuota. Null si la respuesta no trae {@code fee_details}.
 * @param netReceivedAmount    {@code transaction_details.net_received_amount}; null si no viene.
 * @param applicationFeeAmount parte de {@code feeAmount} que es comision de MiCuota ({@code type = application_fee}).
 * @param transactionAmount    importe del pago, que tiene que coincidir con el del cobro.
 * @param currency             {@code currency_id}.
 * @param collectorId          cuenta de Mercado Pago que recibio la plata.
 * @param refundedAmount       {@code transaction_amount_refunded}.
 * @param lastUpdatedAt        {@code date_last_updated}: ordena notificaciones que llegan fuera de orden.
 * @param providerStatus       estado tal como lo informa Mercado Pago.
 */
public record MercadoPagoPaymentDetails(
    String paymentId,
    BigDecimal feeAmount,
    BigDecimal netReceivedAmount,
    BigDecimal applicationFeeAmount,
    BigDecimal transactionAmount,
    String currency,
    String collectorId,
    BigDecimal refundedAmount,
    OffsetDateTime lastUpdatedAt,
    String providerStatus
) {

    public static MercadoPagoPaymentDetails fromPayment(JsonNode payment) {
        if (payment == null || payment.isMissingNode() || payment.isNull()) {
            return null;
        }
        JsonNode idNode = payment.path("id");
        String paymentId = idNode.isMissingNode() || idNode.isNull() ? null : idNode.asText();
        if (paymentId == null || paymentId.isBlank()) {
            return null;
        }

        BigDecimal fee = null;
        BigDecimal applicationFee = null;
        JsonNode feeDetails = payment.path("fee_details");
        if (feeDetails.isArray()) {
            fee = BigDecimal.ZERO;
            applicationFee = BigDecimal.ZERO;
            for (JsonNode feeDetail : feeDetails) {
                if ("payer".equalsIgnoreCase(feeDetail.path("fee_payer").asText(""))) {
                    continue;
                }
                BigDecimal amount = decimal(feeDetail.path("amount"));
                if (amount != null) {
                    fee = fee.add(amount);
                    if ("application_fee".equalsIgnoreCase(feeDetail.path("type").asText(""))) {
                        applicationFee = applicationFee.add(amount);
                    }
                }
            }
            fee = fee.setScale(2, RoundingMode.HALF_UP);
            applicationFee = applicationFee.setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal net = decimal(payment.path("transaction_details").path("net_received_amount"));
        return new MercadoPagoPaymentDetails(
            paymentId,
            fee,
            net == null ? null : net.setScale(2, RoundingMode.HALF_UP),
            applicationFee,
            decimal(payment.path("transaction_amount")),
            text(payment.path("currency_id")),
            text(payment.path("collector_id")),
            decimal(payment.path("transaction_amount_refunded")),
            dateTime(text(payment.path("date_last_updated"))),
            text(payment.path("status"))
        );
    }

    private static String text(JsonNode node) {
        String value = node.isMissingNode() || node.isNull() ? "" : node.asText("").trim();
        return value.isEmpty() ? null : value;
    }

    private static OffsetDateTime dateTime(String value) {
        try {
            return value == null ? null : OffsetDateTime.parse(value);
        } catch (DateTimeParseException exception) {
            return null;
        }
    }

    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isMissingNode() || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.decimalValue();
        }
        String text = node.asText("");
        if (text.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(text.trim());
        } catch (NumberFormatException exception) {
            return null;
        }
    }
}
