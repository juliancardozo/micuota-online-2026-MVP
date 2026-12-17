package com.micuota.mvp.integration.pilot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Mercado Pago simulado por HTTP: responde lo minimo que usa MiCuota (OAuth, /users/me, preferencias, preapproval y
 * pagos). Como el real, cada pago solo se puede leer con la credencial de la cuenta que lo cobro. No reemplaza al sandbox.
 */
final class FakeMercadoPago implements AutoCloseable {

    private final ObjectMapper json = new ObjectMapper();
    private final HttpServer server;
    private final AtomicInteger sequence = new AtomicInteger(1000);
    private final Map<String, ObjectNode> resources = new ConcurrentHashMap<>();
    private final Map<String, String> resourceOwner = new ConcurrentHashMap<>();
    final List<JsonNode> preferences = new CopyOnWriteArrayList<>();

    FakeMercadoPago() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newCachedThreadPool(runnable -> {
            Thread thread = new Thread(runnable, "fake-mp");
            thread.setDaemon(true);
            return thread;
        }));
        server.start();
    }

    String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** El codigo OAuth "code-X" conecta la cuenta de cobro X. */
    static String credentialOf(String collectorId) {
        return "synthetic-account-" + collectorId;
    }

    ObjectNode payment(String paymentId, String collectorId, String externalReference, String status, String amount, String currency) {
        ObjectNode payment = json.createObjectNode();
        payment.put("id", Long.parseLong(paymentId));
        payment.put("status", status);
        payment.put("external_reference", externalReference);
        payment.put("transaction_amount", new BigDecimal(amount));
        payment.put("transaction_amount_refunded", 0);
        payment.put("currency_id", currency);
        payment.put("collector_id", Long.parseLong(collectorId));
        payment.put("date_last_updated", "2026-12-17T10:00:00.000-03:00");
        resources.put("/v1/payments/" + paymentId, payment);
        resourceOwner.put("/v1/payments/" + paymentId, credentialOf(collectorId));
        return payment;
    }

    void preapprovalStatus(String preapprovalId, String status) {
        resources.get("/preapproval/" + preapprovalId).put("status", status);
    }

    private void handle(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        String authorization = exchange.getRequestHeaders().getFirst("Authorization");
        String credential = authorization == null ? "" : authorization.replace("Bearer ", "");
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        boolean post = "POST".equals(exchange.getRequestMethod());

        if (post && path.equals("/oauth/token")) {
            String user = json.readTree(body).path("code").asText().replace("code-", "");
            ObjectNode response = json.createObjectNode().put("user_id", Long.parseLong(user)).put("expires_in", 15552000);
            response.put("access_token", credentialOf(user));
            response.put("refresh_token", "refresh-" + user);
            respond(exchange, 200, response);
        } else if (path.equals("/users/me")) {
            respond(exchange, 200, json.createObjectNode().put("nickname", "TESTUSER1"));
        } else if (post && path.equals("/checkout/preferences")) {
            preferences.add(json.readTree(body));
            String id = "pref-" + sequence.incrementAndGet();
            respond(exchange, 201, json.createObjectNode().put("id", id).put("init_point", "https://mp.example.test/checkout?pref_id=" + id));
        } else if (post && path.equals("/preapproval")) {
            String id = "preapproval-" + sequence.incrementAndGet();
            ObjectNode preapproval = json.createObjectNode().put("id", id).put("status", "pending")
                .put("external_reference", json.readTree(body).path("external_reference").asText())
                .put("init_point", "https://mp.example.test/subscriptions?id=" + id);
            resources.put("/preapproval/" + id, preapproval);
            resourceOwner.put("/preapproval/" + id, credential);
            respond(exchange, 201, preapproval);
        } else if (resources.containsKey(path) && credential.equals(resourceOwner.get(path))) {
            respond(exchange, 200, resources.get(path));
        } else {
            respond(exchange, 404, json.createObjectNode().put("message", "not found"));
        }
    }

    private void respond(HttpExchange exchange, int status, JsonNode body) throws IOException {
        byte[] bytes = json.writeValueAsBytes(body);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }

    @Override
    public void close() {
        server.stop(0);
    }
}
