-- Precio fijo: MiCuota deja de cobrar un porcentaje. Solo cambia las cuentas con los valores por defecto;
-- una comision acordada a mano con una cuenta se respeta.
ALTER TABLE tenants ALTER COLUMN take_rate_bps SET DEFAULT 0;
ALTER TABLE tenants ALTER COLUMN advanced_dunning_fee_bps SET DEFAULT 0;

UPDATE tenants SET take_rate_bps = 0 WHERE take_rate_bps = 350;
UPDATE tenants SET advanced_dunning_fee_bps = 0 WHERE advanced_dunning_fee_bps = 120;

CREATE INDEX IF NOT EXISTS idx_payment_operations_teacher_paid_at ON payment_operations (teacher_id, paid_at);
