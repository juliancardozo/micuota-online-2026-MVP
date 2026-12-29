# Recordatorios configurables: plan

**Diseño:** `docs/superpowers/specs/2026-12-29-recordatorios-design.md`

- [x] **Base:** `V20__reminder_settings.sql`. Preferencias en `teacher_profiles` (apagado por defecto) y `reminder_count` / `reminders_muted_by` en `payment_operations`.
- [x] **Preferencias:** `ReminderSettingsService` + `GET/POST /api/backoffice/reminder-settings`, `POST /api/backoffice/payments/{id}/reminders/{mute,unmute}`, `POST /api/public/payments/{token}/mute-reminders`.
- [x] **Envío:** `PaymentRecoveryService.sendReminders(now)`: una consulta elige los cobros; cada uno se bloquea, se revalida y se guarda en su propia transacción.
- [x] **Pantallas:** `#notificaciones`, botón en el cobro, confirmación en `pago.html`.
- [x] **Textos:** landing, chatbot, `docs/core/notifications.md`.

**Casos a probar:** apagado no manda nada; cobros viejos no se mandan al activar; frecuencia y tope; horario; silenciado; el profesional no puede reactivar lo que cortó el cliente; no se toca el cobro de otra cuenta; mail fallido no cuenta; pago en proceso no se reclama.
