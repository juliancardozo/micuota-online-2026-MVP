package com.micuota.mvp.integration.pilot;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.micuota.mvp.service.FunnelService;
import com.micuota.mvp.service.FunnelView;
import com.micuota.mvp.service.OnboardingEmailService;
import com.micuota.mvp.service.PaymentNotificationService;
import com.micuota.mvp.service.PaymentRecoveryService;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

/**
 * Recorrido del piloto por HTTP, como lo hace el navegador, con perfil prod sobre PostgreSQL 16 (migraciones Flyway
 * desde cero) y Mercado Pago simulado. Todos los datos son sinteticos y las claves se generan en cada corrida.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("prod")
class PilotFlowIntegrationTest {

    private static final String SIGNING_KEY = UUID.randomUUID().toString();
    private static final FakeMercadoPago MERCADO_PAGO = new FakeMercadoPago();
    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final AtomicInteger SEQUENCE = new AtomicInteger(700);

    private final ObjectMapper json = new ObjectMapper();
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    @LocalServerPort
    private int port;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private FunnelService funnelService;
    @Autowired
    private PaymentRecoveryService paymentRecoveryService;
    @MockitoBean
    private OnboardingEmailService onboardingEmailService;
    @MockitoBean
    private PaymentNotificationService paymentNotificationService;

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.builder().start();
        } catch (IOException exception) {
            throw new IllegalStateException(exception);
        }
    }

    @DynamicPropertySource
    static void properties(DynamicPropertyRegistry registry) {
        registry.add("DB_URL", () -> POSTGRES.getJdbcUrl("postgres", "postgres"));
        registry.add("DB_USERNAME", () -> "postgres");
        registry.add("DB_PASSWORD", () -> "postgres");
        registry.add("APP_AUTH_SESSION_SECRET", () -> UUID.randomUUID().toString());
        registry.add("app.payments.mercadopago.base-url", MERCADO_PAGO::baseUrl);
        registry.add("app.payments.mercadopago.webhook-secret", () -> SIGNING_KEY);
        registry.add("app.payments.mercadopago.oauth.client-id", () -> "synthetic-client");
        registry.add("app.payments.mercadopago.oauth.client-secret", () -> UUID.randomUUID().toString());
        registry.add("APP_BASE_URL", () -> "https://api.example.test");
        registry.add("APP_FRONTEND_BASE_URL", () -> "https://micuota.example.test");
        registry.add("APP_PAYMENTS_DEFAULT_PROVIDER", () -> "MERCADOPAGO");
    }

    @AfterAll
    static void stop() throws IOException {
        MERCADO_PAGO.close();
        POSTGRES.close();
    }

    // ---------- Recorrido completo ----------

    @Test
    void academyGetsPaidAndReconciledWithoutTechnicalHelp() throws Exception {
        Academy academy = newAcademy();
        // Acuerdo puntual con comision: el reparto sigue funcionando aunque el plan normal sea 0 %.
        jdbc.update("update tenants set take_rate_bps = 350 where id = (select tenant_id from users where email = ?)",
            "academia" + academy.collectorId + "@example.test");
        JsonNode operation = charge(academy, "10000.00", "ARS");

        assertThat(operation.path("status").asText()).isEqualTo("CREATED");
        JsonNode preference = MERCADO_PAGO.preferences.stream()
            .filter(node -> node.path("external_reference").asText().equals(operation.path("externalReference").asText()))
            .findFirst().orElseThrow();
        assertThat(preference.path("items").get(0).path("currency_id").asText()).isEqualTo("ARS");
        assertThat(preference.path("marketplace_fee").decimalValue()).isEqualByComparingTo("350.00");

        ObjectNode payment = approvedPayment(academy, operation, "10000.00", "ARS");
        addFees(payment, "761.09", "350.00", "8888.91");
        assertThat(webhook(operation, payment).statusCode()).isEqualTo(200);

        JsonNode paid = findOperation(academy, operation);
        assertThat(paid.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(paid.path("reconciliationStatus").asText()).isEqualTo("MATCHED");
        assertThat(paid.path("mpNetReceivedAmount").decimalValue()).isEqualByComparingTo("8888.91");
    }

    @Test
    void fixedPricePlanTakesNoCommissionAndCountsPaidChargesOfAnyMethod() throws Exception {
        Academy academy = newAcademy();
        Academy other = newAcademy();
        JsonNode withMercadoPago = charge(academy, "10000.00", "ARS");
        JsonNode preference = MERCADO_PAGO.preferences.stream()
            .filter(node -> node.path("external_reference").asText().equals(withMercadoPago.path("externalReference").asText()))
            .findFirst().orElseThrow();
        assertThat(preference.has("marketplace_fee")).isFalse();
        assertThat(withMercadoPago.path("netAmountForTeacher").decimalValue()).isEqualByComparingTo("10000.00");
        assertThat(withMercadoPago.path("marketplaceFeeAmount").isNull()).isTrue();
        assertThat(ok(get("/api/backoffice/payment-settings", academy.session)).path("platformFeeBps").asInt()).isZero();
        assertThat(ok(get("/api/backoffice/plan", academy.session)).path("paidThisMonth").asInt()).isZero();

        assertThat(webhook(withMercadoPago, approvedPayment(academy, withMercadoPago, "10000.00", "ARS")).statusCode()).isEqualTo(200);
        for (int i = 0; i < 9; i++) {
            payByHand(academy, i);
        }
        JsonNode atTheLimit = ok(get("/api/backoffice/plan", academy.session));
        assertThat(atTheLimit.path("paidThisMonth").asInt()).isEqualTo(10);
        assertThat(atTheLimit.path("overFree").asBoolean()).isFalse();

        // El cobro 11 pasa el limite y se puede crear y cobrar igual.
        payByHand(academy, 10);
        JsonNode over = ok(get("/api/backoffice/plan", academy.session));
        assertThat(over.path("overFree").asBoolean()).isTrue();
        assertThat(over.path("monthlyPrice").decimalValue()).isEqualByComparingTo("590");

        // Lo pagado en meses anteriores no cuenta, y cada cuenta ve solo lo suyo.
        jdbc.update("update payment_operations set paid_at = paid_at - interval '40 days' where id = ?", withMercadoPago.path("id").asLong());
        assertThat(ok(get("/api/backoffice/plan", academy.session)).path("paidThisMonth").asInt()).isEqualTo(10);
        assertThat(ok(get("/api/backoffice/plan", other.session)).path("paidThisMonth").asInt()).isZero();
        assertThat(get("/api/backoffice/plan", "sesion-invalida").statusCode()).isGreaterThanOrEqualTo(400);
    }

    @Test
    void funnelFollowsAccountsFromVisitToSecondMonth() throws Exception {
        String source = "musica_embudo";
        for (int i = 0; i < 4; i++) {
            assertThat(post("/api/public/visits", null, json.createObjectNode().put("source", source), Map.of()).statusCode()).isEqualTo(204);
        }
        Academy onlyAccount = academyFrom(source);
        Academy sent = academyFrom(source);
        Academy paidRecently = academyFrom(source);
        Academy cameBack = academyFrom(source);
        Academy didNotComeBack = academyFrom(source);
        Academy beforeMeasuring = academyFrom(source);
        jdbc.update("update tenants set signup_source = null where id = " + TENANT_OF, beforeMeasuring.email());
        payByHand(beforeMeasuring, 1);

        long sentId = manualCharge(sent, 1);
        assertThat(post("/api/backoffice/payments/" + sentId + "/shared", onlyAccount.session, json.createObjectNode(), Map.of()).statusCode())
            .as("una cuenta no puede tocar el cobro de otra").isGreaterThanOrEqualTo(400);
        ok(post("/api/backoffice/payments/" + sentId + "/shared", sent.session, json.createObjectNode(), Map.of()));
        Object firstShare = jdbc.queryForObject("select shared_at from payment_operations where id = ?", Object.class, sentId);
        ok(post("/api/backoffice/payments/" + sentId + "/shared", sent.session, json.createObjectNode(), Map.of()));
        assertThat(jdbc.queryForObject("select shared_at from payment_operations where id = ?", Object.class, sentId)).isEqualTo(firstShare);

        payByHand(paidRecently, 1);
        payInMonthsAgo(cameBack, 3);
        payInMonthsAgo(cameBack, 2);
        payInMonthsAgo(didNotComeBack, 3);
        payInMonthsAgo(didNotComeBack, 1); // volvio, pero no al mes siguiente

        FunnelView.Row row = funnelRow(source);
        assertThat(row.visits()).isEqualTo(4);
        assertThat(row.accounts()).isEqualTo(5);
        assertThat(row.sent()).isEqualTo(4);
        assertThat(row.paid()).isEqualTo(3);
        assertThat(row.secondMonthEligible()).isEqualTo(2);
        assertThat(row.secondMonth()).isEqualTo(1);
        assertThat(get("/api/admin/funnel", sent.session).statusCode()).isGreaterThanOrEqualTo(400);
    }

    @Test
    void visitsNeverStorePersonalDataNorTests() throws Exception {
        for (String source : List.of("ana@example.test", "099123456", "https://example.test/?c=secreto", "prueba")) {
            assertThat(post("/api/public/visits", null, json.createObjectNode().put("source", source), Map.of("X-Forwarded-For", "10.9.9.1")).statusCode())
                .isEqualTo(204);
        }
        assertThat(jdbc.queryForList("select source from site_visits_daily", String.class))
            .contains("otro").doesNotContain("prueba").allMatch(value -> value.matches("[a-z0-9_-]{1,40}") && !value.contains("099123456"));
        for (int i = 0; i < 40; i++) {
            post("/api/public/visits", null, json.createObjectNode().put("source", "abuso"), Map.of("X-Forwarded-For", "10.9.9.2"));
        }
        assertThat(funnelRow("abuso").visits()).isEqualTo(30);
    }

    private static final String TENANT_OF = "(select tenant_id from users where email = ?)";

    private FunnelView.Row funnelRow(String source) {
        return funnelService.funnel().bySource().stream().filter(row -> row.label().equals(source)).findFirst().orElseThrow();
    }

    private Academy academyFrom(String source) throws Exception {
        return newAcademy(source);
    }

    private void payInMonthsAgo(Academy academy, int months) throws Exception {
        long id = payByHand(academy, 100 + months);
        jdbc.update("update payment_operations set paid_at = date_trunc('month', now()) - make_interval(months => ?) + interval '10 days' where id = ?", months, id);
    }

    private long manualCharge(Academy academy, int n) throws Exception {
        ObjectNode body = chargeBody(academy, (2000 + n) + ".00", "ARS").put("provider", "MANUAL");
        return ok(post("/api/backoffice/payments/one-time", academy.session, body, Map.of())).path("id").asLong();
    }

    private long payByHand(Academy academy, int n) throws Exception {
        ObjectNode body = chargeBody(academy, (1000 + n) + ".00", "ARS").put("provider", "MANUAL");
        JsonNode operation = ok(post("/api/backoffice/payments/one-time", academy.session, body, Map.of()));
        ok(post("/api/backoffice/payments/" + operation.path("id").asLong() + "/mark-paid", academy.session,
            json.createObjectNode().put("method", "CASH"), Map.of()));
        return operation.path("id").asLong();
    }

    @Test
    void returningFromCheckoutNeverCreditsThePayment() throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = charge(academy, "500.00", "ARS");

        HttpResponse<String> response = get("/api/callbacks/success/by-reference?externalReference="
            + operation.path("externalReference").asText() + "&status=approved&collection_status=approved", null);

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(findOperation(academy, operation).path("status").asText()).isEqualTo("CREATED");
    }

    @Test
    void bankTransferIsMarkedByHandAndCarriesNoCommission() throws Exception {
        Academy academy = newAcademy();
        ObjectNode body = chargeBody(academy, "8000.00", "ARS").put("provider", "MANUAL");
        JsonNode operation = ok(post("/api/backoffice/payments/one-time", academy.session, body, Map.of()));

        JsonNode paid = ok(post("/api/backoffice/payments/" + operation.path("id").asLong() + "/mark-paid", academy.session,
            json.createObjectNode().put("method", "TRANSFER"), Map.of()));

        assertThat(paid.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(paid.path("processingFeeAmount").decimalValue()).isEqualByComparingTo("0");
        assertThat(paid.path("netAmountForTeacher").decimalValue()).isEqualByComparingTo("8000.00");
    }

    // ---------- Autenticidad e integridad del pago ----------

    @Test
    void webhookWithoutValidSignatureIsRejected() throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = charge(academy, "900.00", "ARS");
        ObjectNode payment = approvedPayment(academy, operation, "900.00", "ARS");

        assertThat(post(webhookPath(operation), null, webhookBody(payment), Map.of("x-signature", "ts=1,v1=deadbeef")).statusCode()).isEqualTo(400);
        assertThat(findOperation(academy, operation).path("status").asText()).isEqualTo("CREATED");
    }

    @Test
    void paymentWithDifferentAmountIsNotCredited() throws Exception {
        assertNotCredited("1.00", "ARS");
    }

    @Test
    void paymentInDifferentCurrencyIsNotCredited() throws Exception {
        assertNotCredited("10000.00", "UYU");
    }

    private void assertNotCredited(String paidAmount, String paidCurrency) throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = charge(academy, "10000.00", "ARS");

        assertThat(webhook(operation, approvedPayment(academy, operation, paidAmount, paidCurrency)).statusCode()).isEqualTo(200);

        JsonNode stored = findOperation(academy, operation);
        assertThat(stored.path("status").asText()).isNotEqualTo("SUCCESS");
        assertThat(stored.path("reconciliationStatus").asText()).isEqualTo("MISMATCH");
        paymentRecoveryService.runDailyReconciliation();
        assertThat(findOperation(academy, operation).path("reconciliationStatus").asText()).isEqualTo("MISMATCH");
    }

    @Test
    void oneAcademyCannotMarkAnotherAcademysChargeAsPaid() throws Exception {
        Academy victim = newAcademy();
        Academy attacker = newAcademy();
        JsonNode victimOperation = charge(victim, "10000.00", "ARS");
        JsonNode attackerOperation = charge(attacker, "10000.00", "ARS");
        // Pago en la cuenta del atacante con la referencia del cobro de la victima.
        ObjectNode payment = MERCADO_PAGO.payment(nextPaymentId(), attacker.collectorId,
            victimOperation.path("externalReference").asText(), "approved", "10000.00", "ARS");

        webhook(attackerOperation, payment);

        assertThat(findOperation(victim, victimOperation).path("status").asText()).isEqualTo("CREATED");
        assertThat(findOperation(attacker, attackerOperation).path("status").asText()).isEqualTo("CREATED");
    }

    @Test
    void partialReferenceDoesNotMatchSomeoneElsesCharge() throws Exception {
        Academy attacker = newAcademy();
        JsonNode attackerOperation = charge(attacker, "10000.00", "ARS");
        Academy victim = newAcademy();
        JsonNode victimOperation = charge(victim, "10000.00", "ARS");

        webhook(attackerOperation, MERCADO_PAGO.payment(nextPaymentId(), attacker.collectorId, "MC-", "approved", "10000.00", "ARS"));

        assertThat(findOperation(victim, victimOperation).path("status").asText()).isEqualTo("CREATED");
    }

    @Test
    void concurrentDuplicatedWebhooksCreditOnce() throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = charge(academy, "1200.00", "ARS");
        ObjectNode payment = approvedPayment(academy, operation, "1200.00", "ARS");

        List<Integer> statuses = inParallel(8, () -> webhook(operation, payment).statusCode());

        assertThat(statuses).containsOnly(200);
        assertThat(jdbc.queryForObject("select count(*) from payment_events where operation_id = ? and event_type = 'PAYMENT_STATUS_CHANGED'",
            Integer.class, operation.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void lateNotificationDoesNotRevertTheCredit() throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = charge(academy, "700.00", "ARS");
        ObjectNode payment = approvedPayment(academy, operation, "700.00", "ARS");
        webhook(operation, payment);

        // Lectura vieja del mismo pago que se procesa despues de la aprobada.
        payment.put("status", "in_process").put("date_last_updated", "2026-12-17T09:00:00.000-03:00");
        webhook(operation, payment);

        assertThat(findOperation(academy, operation).path("status").asText()).isEqualTo("SUCCESS");
    }

    @Test
    void secondApprovedPaymentIsFlaggedForReview() throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = charge(academy, "700.00", "ARS");
        ObjectNode first = approvedPayment(academy, operation, "700.00", "ARS");
        webhook(operation, first);
        webhook(operation, approvedPayment(academy, operation, "700.00", "ARS"));

        JsonNode stored = findOperation(academy, operation);
        assertThat(stored.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(stored.path("mpPaymentId").asText()).isEqualTo(first.path("id").asText());
        assertThat(stored.path("reconciliationStatus").asText()).isEqualTo("MISMATCH");
    }

    @Test
    void partialRefundIsVisibleForReview() throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = charge(academy, "1000.00", "ARS");
        ObjectNode payment = approvedPayment(academy, operation, "1000.00", "ARS");
        webhook(operation, payment);

        payment.put("transaction_amount_refunded", 400).put("date_last_updated", "2026-12-17T11:00:00.000-03:00");
        webhook(operation, payment);

        JsonNode stored = findOperation(academy, operation);
        assertThat(stored.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(stored.path("reconciliationStatus").asText()).isEqualTo("MISMATCH");
        assertThat(stored.path("mpRefundedAmount").decimalValue()).isEqualByComparingTo("400.00");
    }

    @Test
    void refundedPaymentDoesNotSendReminders() throws Exception {
        assertNoRemindersAfter("refunded");
    }

    @Test
    void chargedBackPaymentDoesNotSendReminders() throws Exception {
        assertNoRemindersAfter("charged_back");
    }

    private void assertNoRemindersAfter(String status) throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = charge(academy, "1000.00", "ARS");
        ObjectNode payment = approvedPayment(academy, operation, "1000.00", "ARS");
        webhook(operation, payment);
        payment.put("status", status).put("date_last_updated", "2026-12-17T11:00:00.000-03:00");
        webhook(operation, payment);

        assertThat(findOperation(academy, operation).path("status").asText()).isEqualTo("FAILURE");
        remindersSince(academy, "10 days");
        paymentRecoveryService.sendReminders(noonInDays(8));
        assertReminders(academy, 0);
    }

    @Test
    void remindersAreOffUntilTheProfessionalTurnsThemOn() throws Exception {
        Academy academy = newAcademy();
        charge(academy, "1000.00", "ARS");
        JsonNode settings = ok(get("/api/backoffice/reminder-settings", academy.session));
        assertThat(settings.path("enabled").asBoolean()).isFalse();
        assertThat(settings.path("frequency").asText()).isEqualTo("EVERY_3_DAYS");

        paymentRecoveryService.sendReminders(noonInDays(8));
        assertReminders(academy, 0);
    }

    @Test
    void overdueRemindersRespectFrequencyHoursAndLimit() throws Exception {
        Academy academy = newAcademy();
        reminders(academy, true, "EVERY_3_DAYS", true, false, false);
        JsonNode operation = charge(academy, "1000.00", "ARS");

        paymentRecoveryService.sendReminders(noonInDays(3));
        assertReminders(academy, 0);
        paymentRecoveryService.sendReminders(noonInDays(8).withHour(8));
        paymentRecoveryService.sendReminders(noonInDays(8).withHour(20));
        assertReminders(academy, 0);
        paymentRecoveryService.sendReminders(noonInDays(8));
        paymentRecoveryService.sendReminders(noonInDays(8).plusHours(7));
        paymentRecoveryService.sendReminders(noonInDays(10));
        assertReminders(academy, 1);
        paymentRecoveryService.sendReminders(noonInDays(11));
        paymentRecoveryService.sendReminders(noonInDays(14));
        assertReminders(academy, 3);
        paymentRecoveryService.sendReminders(noonInDays(60));
        assertReminders(academy, 3);
        assertThat(jdbc.queryForObject("select count(*) from payment_events where operation_id = ? and event_type = 'REMINDER_SENT'",
            Integer.class, operation.path("id").asLong())).isEqualTo(3);
    }

    @Test
    void onceAndWeeklyFrequencies() throws Exception {
        Academy once = newAcademy();
        Academy weekly = newAcademy();
        reminders(once, true, "ONCE", true, false, false);
        reminders(weekly, true, "WEEKLY", true, false, false);
        charge(once, "1000.00", "ARS");
        charge(weekly, "1000.00", "ARS");

        paymentRecoveryService.sendReminders(noonInDays(8));
        paymentRecoveryService.sendReminders(noonInDays(12));
        assertReminders(weekly, 1);
        paymentRecoveryService.sendReminders(noonInDays(15));
        assertReminders(once, 1);
        assertReminders(weekly, 2);
    }

    @Test
    void turningRemindersOnDoesNotChaseOldCharges() throws Exception {
        Academy academy = newAcademy();
        JsonNode old = charge(academy, "1000.00", "ARS");
        jdbc.update("update payment_operations set created_at = now() - interval '30 days', due_at = now() - interval '23 days' where id = ?",
            old.path("id").asLong());
        reminders(academy, true, "EVERY_3_DAYS", true, true, true);

        paymentRecoveryService.sendReminders(noonInDays(1));
        assertReminders(academy, 0);
    }

    @Test
    void pendingAndFailedCasesAreChosenSeparately() throws Exception {
        Academy pending = newAcademy();
        Academy failed = newAcademy();
        reminders(pending, true, "ONCE", false, true, false);
        reminders(failed, true, "ONCE", false, false, true);
        charge(pending, "1000.00", "ARS");
        JsonNode untouched = charge(failed, "1000.00", "ARS");

        paymentRecoveryService.sendReminders(noonInDays(2));
        assertReminders(pending, 1);
        assertReminders(failed, 0);

        jdbc.update("update payment_operations set status = 'PENDING' where id = ?", untouched.path("id").asLong());
        paymentRecoveryService.sendReminders(noonInDays(9));
        assertReminders(failed, 0);
        jdbc.update("update payment_operations set status = 'FAILURE', updated_at = now() where id = ?", untouched.path("id").asLong());
        paymentRecoveryService.sendReminders(noonInDays(9));
        assertReminders(failed, 1);
    }

    @Test
    void aMutedChargeGetsNoRemindersAndTheClientHasTheLastWord() throws Exception {
        Academy academy = newAcademy();
        Academy other = newAcademy();
        reminders(academy, true, "EVERY_3_DAYS", true, false, false);
        JsonNode operation = charge(academy, "1000.00", "ARS");
        String path = "/api/backoffice/payments/" + operation.path("id").asLong() + "/reminders/";
        ObjectNode empty = json.createObjectNode();

        assertThat(post(path + "mute", other.session, empty, Map.of()).statusCode()).isEqualTo(400);
        assertThat(ok(post(path + "mute", academy.session, empty, Map.of())).path("remindersMutedBy").asText()).isEqualTo("PROFESSIONAL");
        paymentRecoveryService.sendReminders(noonInDays(8));
        assertReminders(academy, 0);

        assertThat(ok(post(path + "unmute", academy.session, empty, Map.of())).path("remindersMutedBy").isNull()).isTrue();
        paymentRecoveryService.sendReminders(noonInDays(8));
        assertReminders(academy, 1);

        String token = operation.path("publicToken").asText();
        assertThat(post("/api/public/payments/" + token + "/mute-reminders", null, empty, Map.of()).statusCode()).isEqualTo(200);
        assertThat(post("/api/public/payments/inexistente/mute-reminders", null, empty, Map.of()).statusCode()).isEqualTo(400);
        assertThat(post(path + "unmute", academy.session, empty, Map.of()).statusCode()).isEqualTo(400);
        paymentRecoveryService.sendReminders(noonInDays(20));
        assertReminders(academy, 1);
        assertThat(findOperation(academy, operation).path("status").asText()).isEqualTo("CREATED");
    }

    @Test
    void aReminderThatCouldNotBeSentDoesNotCount() throws Exception {
        Academy academy = newAcademy();
        reminders(academy, true, "ONCE", true, false, false);
        JsonNode operation = charge(academy, "1000.00", "ARS");
        when(paymentNotificationService.sendDunningReminderEmail(eq(academy.studentEmail), anyString(), any(), anyString(), anyString())).thenReturn(false);

        paymentRecoveryService.sendReminders(noonInDays(8));
        assertThat(findOperation(academy, operation).path("reminderCount").asInt()).isZero();
    }

    @Test
    void remindersNeedAtLeastOneCase() throws Exception {
        Academy academy = newAcademy();
        assertThat(post("/api/backoffice/reminder-settings", academy.session, reminderBody(true, "ONCE", false, false, false), Map.of()).statusCode())
            .isEqualTo(400);
    }

    private ObjectNode reminderBody(boolean enabled, String frequency, boolean overdue, boolean pending, boolean failed) {
        return json.createObjectNode().put("enabled", enabled).put("frequency", frequency)
            .put("overdue", overdue).put("pending", pending).put("failed", failed);
    }

    private void reminders(Academy academy, boolean enabled, String frequency, boolean overdue, boolean pending, boolean failed) throws Exception {
        when(paymentNotificationService.sendDunningReminderEmail(eq(academy.studentEmail), anyString(), any(), anyString(), anyString())).thenReturn(true);
        ok(post("/api/backoffice/reminder-settings", academy.session, reminderBody(enabled, frequency, overdue, pending, failed), Map.of()));
    }

    private void remindersSince(Academy academy, String age) throws Exception {
        reminders(academy, true, "EVERY_3_DAYS", true, true, true);
        jdbc.update("update teacher_profiles set remind_overdue_since = now() - ?::interval, remind_pending_since = now() - ?::interval, "
            + "remind_failed_since = now() - ?::interval where id = (select teacher_id from payment_operations where student_user_id = ? limit 1)",
            age, age, age, academy.studentId);
    }

    private void assertReminders(Academy academy, int times) {
        verify(paymentNotificationService, times(times)).sendDunningReminderEmail(eq(academy.studentEmail), anyString(), any(), anyString(), anyString());
    }

    private static OffsetDateTime noonInDays(int days) {
        return LocalDate.now(ZoneId.of("America/Montevideo")).plusDays(days).atTime(12, 0).atZone(ZoneId.of("America/Montevideo")).toOffsetDateTime();
    }

    @Test
    void authorizedSubscriptionIsNotAPaymentUntilMoneyArrives() throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = ok(post("/api/backoffice/payments/subscriptions", academy.session, chargeBody(academy, "5000.00", "ARS"), Map.of()));
        String preapprovalId = operation.path("providerReference").asText();
        MERCADO_PAGO.preapprovalStatus(preapprovalId, "authorized");

        ObjectNode body = json.createObjectNode().put("type", "subscription_preapproval");
        body.putObject("data").put("id", preapprovalId);
        assertThat(post(webhookPath(operation), null, body, signed(preapprovalId)).statusCode()).isEqualTo(200);
        assertThat(findOperation(academy, operation).path("status").asText()).isNotEqualTo("SUCCESS");

        webhook(operation, approvedPayment(academy, operation, "5000.00", "ARS"));
        JsonNode paid = findOperation(academy, operation);
        assertThat(paid.path("status").asText()).isEqualTo("SUCCESS");
        assertThat(paid.path("marketplaceFeeAmount").isNull()).isTrue();
    }

    @Test
    void subscriptionNetDoesNotDiscountACommissionNobodyCollects() throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = ok(post("/api/backoffice/payments/subscriptions", academy.session, chargeBody(academy, "5000.00", "ARS"), Map.of()));

        assertThat(operation.path("netAmountForTeacher").decimalValue()).isEqualByComparingTo("5000.00");
    }

    // ---------- Duplicados al crear ----------

    @Test
    void retryingTheSameChargeDoesNotDuplicateIt() throws Exception {
        Academy academy = newAcademy();
        Map<String, String> key = Map.of("Idempotency-Key", "intento-" + academy.collectorId);

        JsonNode first = ok(post("/api/backoffice/payments/one-time", academy.session, chargeBody(academy, "300.00", "ARS"), key));
        JsonNode retry = ok(post("/api/backoffice/payments/one-time", academy.session, chargeBody(academy, "300.00", "ARS"), key));

        assertThat(retry.path("id").asLong()).isEqualTo(first.path("id").asLong());
        assertThat(operations(academy)).hasSize(1);
        // La misma clave con otro monto es un error del cliente, no un cobro nuevo.
        assertThat(post("/api/backoffice/payments/one-time", academy.session, chargeBody(academy, "301.00", "ARS"), key).statusCode()).isEqualTo(400);
    }

    @Test
    void parallelRetriesOfTheSameChargeLeaveASingleOne() throws Exception {
        Academy academy = newAcademy();
        Map<String, String> key = Map.of("Idempotency-Key", "paralelo-" + academy.collectorId);

        inParallel(6, () -> post("/api/backoffice/payments/one-time", academy.session, chargeBody(academy, "300.00", "ARS"), key).statusCode());

        assertThat(operations(academy)).hasSize(1);
    }

    @Test
    void retryingAMonthlyManualChargeKeepsASingleTemplate() throws Exception {
        Academy academy = newAcademy();
        Map<String, String> key = Map.of("Idempotency-Key", "mensual-" + academy.collectorId);
        ObjectNode body = chargeBody(academy, "300.00", "ARS").put("provider", "MANUAL");

        ok(post("/api/backoffice/payments/subscriptions", academy.session, body, key));
        ok(post("/api/backoffice/payments/subscriptions", academy.session, body, key));

        assertThat(ok(get("/api/backoffice/recurring-charges", academy.session))).hasSize(1);
    }

    @Test
    void chargeWithoutCurrencyIsRejected() throws Exception {
        Academy academy = newAcademy();
        ObjectNode body = chargeBody(academy, "300.00", "ARS");
        body.remove("currency");

        assertThat(post("/api/backoffice/payments/one-time", academy.session, body, Map.of()).statusCode()).isEqualTo(422);
        assertThat(operations(academy)).isEmpty();
    }

    // ---------- Aislamiento y exposicion ----------

    @Test
    void academiesDoNotSeeEachOther() throws Exception {
        Academy one = newAcademy();
        Academy other = newAcademy();
        long operationId = charge(one, "100.00", "ARS").path("id").asLong();

        assertThat(get("/api/backoffice/payments/" + operationId + "/events", other.session).statusCode()).isEqualTo(400);
        assertThat(post("/api/backoffice/payments/" + operationId + "/mark-paid", other.session,
            json.createObjectNode().put("method", "CASH"), Map.of()).statusCode()).isEqualTo(400);
        assertThat(get("/api/backoffice/users", other.session).body()).doesNotContain(one.studentEmail);
        ObjectNode foreignStudent = chargeBody(other, "100.00", "ARS").put("studentUserId", one.studentId);
        assertThat(post("/api/backoffice/payments/one-time", other.session, foreignStudent, Map.of()).statusCode()).isEqualTo(400);
    }

    @Test
    void paymentPageCannotBeEnumeratedByNumber() throws Exception {
        Academy academy = newAcademy();
        JsonNode operation = charge(academy, "100.00", "ARS");

        assertThat(get("/api/public/payments/" + operation.path("id").asLong(), null).statusCode()).isEqualTo(400);
        assertThat(get("/api/callbacks/success?operationId=" + operation.path("id").asLong(), null).headers().firstValue("Location").orElse(""))
            .doesNotContain(operation.path("publicToken").asText("sin-token"));
        String publicToken = operation.path("publicToken").asText();
        assertThat(publicToken).hasSizeGreaterThanOrEqualTo(32);
        JsonNode view = ok(get("/api/public/payments/" + publicToken, null));
        assertThat(view.path("amount").decimalValue()).isEqualByComparingTo("100.00");
        assertThat(view.toString()).doesNotContain(academy.studentEmail).doesNotContain("synthetic-account");
    }

    @Test
    void operationResponseDoesNotExposeProviderPayload() throws Exception {
        assertThat(charge(newAcademy(), "100.00", "ARS").has("rawResponse")).isFalse();
    }

    @Test
    void healthIsSplitAndHidesInternals() throws Exception {
        assertThat(get("/actuator/health/liveness", null).statusCode()).isEqualTo(200);
        assertThat(get("/actuator/health/readiness", null).statusCode()).isEqualTo(200);
        assertThat(get("/actuator/health", null).body()).doesNotContain("PostgreSQL").doesNotContain("diskSpace");
        assertThat(get("/actuator/metrics", null).statusCode()).isNotEqualTo(200);
        assertThat(get("/actuator/prometheus", null).statusCode()).isNotEqualTo(200);
    }

    @Test
    void crmRejectsTheDevelopmentKeyInProduction() throws Exception {
        HttpRequest request = HttpRequest.newBuilder(uri("/api/crm/leads")).header("Authorization", "Bearer micuota-crm-dev-key").build();
        assertThat(http.send(request, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(400);
    }

    @Test
    void corsOnlyAcceptsOwnOrigins() throws Exception {
        assertThat(corsStatus("https://micuota.online")).isEqualTo(200);
        assertThat(corsStatus("https://deploy-preview-21--micuota.netlify.app")).isEqualTo(200);
        assertThat(corsStatus("https://otro-sitio.netlify.app")).isEqualTo(403);
    }

    private int corsStatus(String origin) throws Exception {
        // HttpClient no deja definir Origin: se usa curl, que esta en macOS y en los runners de CI.
        Process process = new ProcessBuilder("curl", "-s", "-o", "/dev/null", "-w", "%{http_code}", "-H", "Origin: " + origin,
            uri("/api/public/platform").toString()).start();
        return Integer.parseInt(new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim());
    }

    /** Muestra informativa (una sola conexion, equipo local, proveedor simulado): no reemplaza medir en Render. */
    @Test
    void reportsLatencySample() throws Exception {
        Academy academy = newAcademy();
        String publicPath = "/api/public/payments/" + charge(academy, "100.00", "ARS").path("publicToken").asText();
        for (int i = 0; i < 50; i++) {
            ok(get(publicPath, null));
        }
        report("ver cobro", 300, () -> ok(get(publicPath, null)));
        report("listar cobros", 300, () -> ok(get("/api/backoffice/payments", academy.session)));
        report("crear cobro", 100, () -> charge(academy, "100.00", "ARS"));
    }

    private static void report(String name, int samples, Callable<?> task) throws Exception {
        long[] micros = new long[samples];
        for (int i = 0; i < samples; i++) {
            long start = System.nanoTime();
            task.call();
            micros[i] = (System.nanoTime() - start) / 1000;
        }
        java.util.Arrays.sort(micros);
        System.out.printf("LATENCIA %s n=%d p50=%.1fms p95=%.1fms%n", name, samples, micros[samples / 2] / 1000.0, micros[(int) (samples * 0.95)] / 1000.0);
    }

    // ---------- Apoyo ----------

    private record Academy(String session, String collectorId, long studentId, String studentEmail) {
        String email() {
            return "academia" + collectorId + "@example.test";
        }
    }

    private Academy newAcademy() throws Exception {
        return newAcademy(null);
    }

    private Academy newAcademy(String signupSource) throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String email = "academia" + n + "@example.test";
        ok(post("/api/auth/email-code", null, json.createObjectNode().put("email", email), Map.of("X-Forwarded-For", "10.0.0." + (n % 250))));
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(onboardingEmailService, atLeastOnce()).sendLoginCode(eq(email), code.capture(), anyInt());
        String session = ok(post("/api/auth/email-code/verify", null,
            json.createObjectNode().put("email", email).put("code", code.getValue()).put("fullName", "Academia " + n).put("signupSource", signupSource), Map.of()))
            .findValue("token").asText();

        String authorizeUrl = ok(get("/api/mercadopago/oauth/authorize", session)).path("url").asText();
        String state = URLDecoder.decode(authorizeUrl.replaceAll(".*[?&]state=([^&]*).*", "$1"), StandardCharsets.UTF_8);
        assertThat(get("/api/mercadopago/oauth/callback?code=code-" + n + "&state=" + state, null).headers().firstValue("Location").orElse(""))
            .contains("mp=conectado");

        String studentEmail = "alumno" + n + "@example.test";
        ok(post("/api/backoffice/users", session,
            json.createObjectNode().put("fullName", "Alumno " + n).put("email", studentEmail).put("role", "STUDENT"), Map.of()));
        long studentId = userId(studentEmail);
        JsonNode course = ok(post("/api/backoffice/courses", session,
            json.createObjectNode().put("teacherUserId", userId(email)).put("name", "Curso " + n).put("description", "Sintetico"), Map.of()));
        ok(post("/api/backoffice/enrollments", session,
            json.createObjectNode().put("courseId", course.path("id").asLong()).put("studentUserId", studentId), Map.of()));
        return new Academy(session, String.valueOf(n), studentId, studentEmail);
    }

    private long userId(String email) {
        return jdbc.queryForObject("select id from users where email = ?", Long.class, email);
    }

    private ObjectNode chargeBody(Academy academy, String amount, String currency) {
        return json.createObjectNode().put("provider", "MERCADOPAGO").put("description", "Cuota sintetica")
            .put("amount", new BigDecimal(amount)).put("currency", currency)
            .put("payerEmail", academy.studentEmail).put("studentUserId", academy.studentId);
    }

    private JsonNode charge(Academy academy, String amount, String currency) throws Exception {
        return ok(post("/api/backoffice/payments/one-time", academy.session, chargeBody(academy, amount, currency), Map.of()));
    }

    private ObjectNode approvedPayment(Academy academy, JsonNode operation, String amount, String currency) {
        return MERCADO_PAGO.payment(nextPaymentId(), academy.collectorId, operation.path("externalReference").asText(), "approved", amount, currency);
    }

    private static void addFees(ObjectNode payment, String mercadoPagoFee, String applicationFee, String net) {
        var fees = payment.putArray("fee_details");
        fees.addObject().put("type", "mercadopago_fee").put("fee_payer", "collector").put("amount", new BigDecimal(mercadoPagoFee));
        fees.addObject().put("type", "application_fee").put("fee_payer", "collector").put("amount", new BigDecimal(applicationFee));
        payment.putObject("transaction_details").put("net_received_amount", new BigDecimal(net));
    }

    private static String nextPaymentId() {
        return "9000" + SEQUENCE.incrementAndGet();
    }

    private String webhookPath(JsonNode operation) {
        return "/api/callbacks/mercadopago?externalReference=" + operation.path("externalReference").asText();
    }

    private ObjectNode webhookBody(ObjectNode payment) {
        ObjectNode body = json.createObjectNode().put("type", "payment");
        body.putObject("data").put("id", payment.path("id").asText());
        return body;
    }

    private HttpResponse<String> webhook(JsonNode operation, ObjectNode payment) throws Exception {
        return post(webhookPath(operation), null, webhookBody(payment), signed(payment.path("id").asText()));
    }

    private Map<String, String> signed(String dataId) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(SIGNING_KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String hash = HexFormat.of().formatHex(mac.doFinal(("id:" + dataId + ";request-id:req-1;ts:1700000000;").getBytes(StandardCharsets.UTF_8)));
        return Map.of("x-request-id", "req-1", "x-signature", "ts=1700000000,v1=" + hash);
    }

    private List<JsonNode> operations(Academy academy) throws Exception {
        List<JsonNode> result = new ArrayList<>();
        ok(get("/api/backoffice/payments", academy.session)).forEach(result::add);
        return result;
    }

    private JsonNode findOperation(Academy academy, JsonNode operation) throws Exception {
        return operations(academy).stream().filter(node -> node.path("id").asLong() == operation.path("id").asLong()).findFirst().orElseThrow();
    }

    private <T> List<T> inParallel(int times, Callable<T> task) throws Exception {
        try (ExecutorService executor = Executors.newFixedThreadPool(times)) {
            List<T> results = new ArrayList<>();
            for (Future<T> future : executor.invokeAll(Collections.nCopies(times, task))) {
                results.add(future.get());
            }
            return results;
        }
    }

    private URI uri(String path) {
        return URI.create("http://127.0.0.1:" + port + path);
    }

    private HttpResponse<String> get(String path, String session) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path));
        if (session != null) {
            request.header("X-Auth-Token", session);
        }
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String session, JsonNode body, Map<String, String> headers) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
        if (session != null) {
            request.header("X-Auth-Token", session);
        }
        headers.forEach(request::header);
        return http.send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private JsonNode ok(HttpResponse<String> response) throws Exception {
        assertThat(response.statusCode()).as(response.body()).isEqualTo(200);
        return json.readTree(response.body());
    }
}
