package com.micuota.mvp.integration.pilot;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;

/** Actualizar una base que quedo en V16 con cobros cargados, y poder volver a la version anterior de la app. */
class MigrationFromPreviousSchemaTest {

    private static final String INSERT_AS_PREVIOUS_VERSION = """
        insert into payment_operations (teacher_id, provider, flow_type, amount, currency, description, checkout_url,
            provider_reference, status, raw_response, created_at)
        values (1, 'MERCADOPAGO', 'ONE_TIME', 1500.00, 'ARS', 'Sintetico', 'https://example.test', 'pref', 'SUCCESS', '{}', now())
        """;

    @Test
    void upgradesFromV16KeepingAmountsAndAllowsRollback() throws Exception {
        try (EmbeddedPostgres postgres = EmbeddedPostgres.start();
             Connection connection = postgres.getPostgresDatabase().getConnection();
             Statement sql = connection.createStatement()) {
            Flyway.configure().dataSource(postgres.getPostgresDatabase()).target("16").load().migrate();
            for (int i = 0; i < 3; i++) {
                sql.executeUpdate(INSERT_AS_PREVIOUS_VERSION);
            }

            sql.executeUpdate("update payment_operations set checkout_url = 'https://example.test/pago.html?operationId=' || id where id = 1");

            Flyway latest = Flyway.configure().dataSource(postgres.getPostgresDatabase()).load();
            assertThat(latest.migrate().migrationsExecuted).isEqualTo(1);
            latest.validate();

            try (ResultSet row = sql.executeQuery(
                "select count(*), count(distinct public_token), sum(amount), min(length(public_token)) from payment_operations")) {
                row.next();
                assertThat(row.getInt(1)).isEqualTo(3);
                assertThat(row.getInt(2)).isEqualTo(3);
                assertThat(row.getBigDecimal(3)).isEqualByComparingTo("4500.00");
                assertThat(row.getInt(4)).isEqualTo(32);
            }
            try (ResultSet links = sql.executeQuery(
                "select id, checkout_url, public_token from payment_operations order by id")) {
                links.next();
                assertThat(links.getString(2)).isEqualTo("https://example.test/pago.html?c=" + links.getString(3));
                links.next();
                assertThat(links.getString(2)).isEqualTo("https://example.test");
            }
            // La version anterior no conoce las columnas nuevas y tiene que poder seguir creando cobros.
            assertThat(sql.executeUpdate(INSERT_AS_PREVIOUS_VERSION)).isEqualTo(1);
            // Y su Flyway, que termina en V16, no tiene que rechazar una base en V17.
            Flyway.configure().dataSource(postgres.getPostgresDatabase()).target("16").load().validate();
        }
    }
}
