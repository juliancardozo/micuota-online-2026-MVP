package com.micuota.mvp.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.micuota.mvp.domain.PaymentFlowType;
import com.micuota.mvp.domain.PaymentProviderType;
import java.math.BigDecimal;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class MercadoPagoGatewayTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock
    private MercadoPagoService mercadoPagoService;

    @Mock
    private MercadoPagoAccountGuard accountGuard;

    private MercadoPagoGateway gateway;

    @BeforeEach
    void setUp() {
        gateway = new MercadoPagoGateway(mercadoPagoService, objectMapper, accountGuard);
    }

    @Test
    void createCheckoutBuildsPreferenceAndUsesMercadoPagoIdAsProviderReference() throws Exception {
        JsonNode response = objectMapper.readTree("""
            {"id":"123456789-abcd","init_point":"https://www.mercadopago.com/checkout/v1/redirect?pref_id=123"}
            """);
        when(mercadoPagoService.createPreference(eq("teacher-token"), any(JsonNode.class)))
            .thenReturn(new MercadoPagoService.MercadoPagoApiResponse(response.toString(), response));

        ProviderCheckoutResult result = gateway.createCheckout(
            PaymentFlowType.ONE_TIME,
            new CreatePaymentRequest(1L, PaymentProviderType.MERCADOPAGO, "Clase de guitarra", new BigDecimal("1200.00"), "uyu", "alumno@example.com", 2L, 3L),
            new TeacherProviderCredentials("teacher-token", "teacher-public-key", null, null, null, null, null),
            "https://micuota.online"
        );

        assertThat(result.providerReference()).isEqualTo("123456789-abcd");
        assertThat(result.externalReference()).startsWith("MC-");
        assertThat(result.checkoutUrl()).contains("mercadopago.com");
        assertThat(result.rawResponse()).contains("\"operation\":\"checkout_preference\"");
        assertThat(result.rawResponse()).contains("\"external_reference\":\"MC-");

        ArgumentCaptor<JsonNode> payload = ArgumentCaptor.forClass(JsonNode.class);
        verify(mercadoPagoService).createPreference(eq("teacher-token"), payload.capture());
        assertThat(payload.getValue().path("items").get(0).path("currency_id").asText()).isEqualTo("UYU");
        assertThat(payload.getValue().path("payer").path("email").asText()).isEqualTo("alumno@example.com");
        assertThat(payload.getValue().path("notification_url").asText()).contains("https://micuota.online/api/callbacks/mercadopago?externalReference=MC-");
        assertThat(payload.getValue().path("back_urls").path("success").asText()).contains("/api/callbacks/success/by-reference");
        assertThat(payload.getValue().has("marketplace_fee")).isFalse();
    }

    @Test
    void testModeLeavesThePayerOutSoATestBuyerCanPay() throws Exception {
        JsonNode response = objectMapper.readTree("""
            {"id":"pref-test","init_point":"https://www.mercadopago.com/checkout/v1/redirect?pref_id=test"}
            """);
        when(accountGuard.testMode()).thenReturn(true);
        when(mercadoPagoService.createPreference(eq("teacher-token"), any(JsonNode.class)))
            .thenReturn(new MercadoPagoService.MercadoPagoApiResponse(response.toString(), response));

        gateway.createCheckout(
            PaymentFlowType.ONE_TIME,
            new CreatePaymentRequest(1L, PaymentProviderType.MERCADOPAGO, "Clase", new BigDecimal("100.00"), "UYU", "alumno@example.com", 2L, 3L),
            new TeacherProviderCredentials("teacher-token", "teacher-public-key", null, null, null, null, null),
            "https://micuota.online"
        );

        ArgumentCaptor<JsonNode> payload = ArgumentCaptor.forClass(JsonNode.class);
        verify(mercadoPagoService).createPreference(eq("teacher-token"), payload.capture());
        assertThat(payload.getValue().has("payer")).isFalse();
    }

    @Test
    void createCheckoutAddsMarketplaceFeeForOAuthConnectedTeachers() throws Exception {
        JsonNode response = objectMapper.readTree("""
            {"id":"pref-fee","init_point":"https://www.mercadopago.com/checkout/v1/redirect?pref_id=fee"}
            """);
        when(mercadoPagoService.createPreference(eq("oauth-token"), any(JsonNode.class)))
            .thenReturn(new MercadoPagoService.MercadoPagoApiResponse(response.toString(), response));

        gateway.createCheckout(
            PaymentFlowType.ONE_TIME,
            new CreatePaymentRequest(1L, PaymentProviderType.MERCADOPAGO, "Clase", new BigDecimal("1000.00"), "UYU", null, null, null),
            new TeacherProviderCredentials("oauth-token", null, null, null, null, null, new BigDecimal("35.00")),
            "https://micuota.online"
        );

        ArgumentCaptor<JsonNode> payload = ArgumentCaptor.forClass(JsonNode.class);
        verify(mercadoPagoService).createPreference(eq("oauth-token"), payload.capture());
        assertThat(payload.getValue().path("marketplace_fee").decimalValue()).isEqualByComparingTo("35.00");
    }

    @Test
    void createCheckoutBuildsPreapprovalForSubscriptions() throws Exception {
        JsonNode response = objectMapper.readTree("""
            {"id":"preapproval-123","init_point":"https://www.mercadopago.com/subscriptions/checkout"}
            """);
        when(mercadoPagoService.createPreapproval(eq("teacher-token"), any(JsonNode.class)))
            .thenReturn(new MercadoPagoService.MercadoPagoApiResponse(response.toString(), response));

        ProviderCheckoutResult result = gateway.createCheckout(
            PaymentFlowType.SUBSCRIPTION,
            new CreatePaymentRequest(1L, PaymentProviderType.MERCADOPAGO, "Mensualidad", new BigDecimal("900.00"), "UYU", "alumno@example.com", 2L, 3L),
            new TeacherProviderCredentials("teacher-token", "teacher-public-key", null, null, null, null, null),
            "https://micuota.online"
        );

        assertThat(result.providerReference()).isEqualTo("preapproval-123");
        assertThat(result.externalReference()).startsWith("MC-");

        ArgumentCaptor<JsonNode> payload = ArgumentCaptor.forClass(JsonNode.class);
        verify(mercadoPagoService).createPreapproval(eq("teacher-token"), payload.capture());
        assertThat(payload.getValue().path("auto_recurring").path("frequency_type").asText()).isEqualTo("months");
        assertThat(payload.getValue().path("external_reference").asText()).startsWith("MC-");
        assertThat(payload.getValue().path("notification_url").asText()).contains("externalReference=MC-");
    }
}
