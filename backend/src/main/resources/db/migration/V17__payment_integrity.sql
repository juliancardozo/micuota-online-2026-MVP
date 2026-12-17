-- Integridad del cobro: link publico opaco, creacion idempotente y datos para conciliar contra Mercado Pago.
-- Solo agrega columnas. public_token tiene default en la base para que la version anterior de la app siga insertando
-- si hay que volver atras.
ALTER TABLE payment_operations
    ADD COLUMN IF NOT EXISTS public_token VARCHAR(64) NOT NULL DEFAULT replace(gen_random_uuid()::text, '-', ''),
    ADD COLUMN IF NOT EXISTS idempotency_key VARCHAR(80),
    ADD COLUMN IF NOT EXISTS reconciliation_detail VARCHAR(120),
    ADD COLUMN IF NOT EXISTS mp_application_fee_amount NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS mp_refunded_amount NUMERIC(19, 2),
    ADD COLUMN IF NOT EXISTS mp_last_updated_at TIMESTAMP WITH TIME ZONE;

CREATE UNIQUE INDEX IF NOT EXISTS uk_payment_operations_public_token ON payment_operations (public_token);
CREATE UNIQUE INDEX IF NOT EXISTS uk_payment_operations_idempotency ON payment_operations (teacher_id, idempotency_key);

-- Los cobros manuales guardaban el link con el numero, que ya no abre.
UPDATE payment_operations
   SET checkout_url = replace(checkout_url, '/pago.html?operationId=' || id, '/pago.html?c=' || public_token)
 WHERE checkout_url LIKE '%/pago.html?operationId=' || id;
