-- Recordatorios por mail: apagados para todas las cuentas (tambien las actuales) hasta que el profesional los active.
-- *_since marca desde cuando rige cada caso: lo que ya estaba asi antes de activarlo no dispara mails.
ALTER TABLE teacher_profiles
    ADD COLUMN reminders_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN reminder_frequency VARCHAR(20) NOT NULL DEFAULT 'EVERY_3_DAYS',
    ADD COLUMN remind_overdue BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN remind_pending BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN remind_failed BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN remind_overdue_since TIMESTAMP WITH TIME ZONE,
    ADD COLUMN remind_pending_since TIMESTAMP WITH TIME ZONE,
    ADD COLUMN remind_failed_since TIMESTAMP WITH TIME ZONE;

-- reminders_muted_by: NULL = no silenciado; PROFESSIONAL o CLIENT = quien lo silencio.
ALTER TABLE payment_operations
    ADD COLUMN reminder_count INTEGER NOT NULL DEFAULT 0,
    ADD COLUMN reminders_muted_by VARCHAR(20);
