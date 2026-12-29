# Recordatorios por mail configurables

**Por qué:** hoy cada cobro pendiente genera un mail al cliente cada unas 6 horas, sin tope y sin forma de frenarlo.

## Diseño (aprobado el 2026-12-29)
- Recordatorios **apagados para todos**, incluidas las cuentas actuales, hasta que cada profesional los active.
- Pantalla "Notificaciones" en Mi cuenta: encendido, frecuencia (una sola vez, cada 3 días, semanal; por defecto cada 3 días) y casos (vencido, pendiente, rechazado; por defecto solo vencido).
- Máximo 3 recordatorios por cobro, solo de 9 a 20 h de Montevideo.
- "Olvidar recordatorio" en cada cobro: corta sus mails sin borrar el cobro. Los silenciados se listan y se reactivan desde Notificaciones.
- El mail lleva un enlace para que el cliente deje de recibir recordatorios de ese cobro.
- Al activarlos, los cobros viejos no disparan una tanda de mails.
- La landing y la documentación dejan de prometer recordatorios automáticos.

**Sin cambios:** mail inicial con el link de pago, códigos de acceso, WhatsApp, conciliación diaria.

## Enfoques
- **Preferencias por profesional en la base (elegido):** permite lo pedido y sobrevive a reinicios.
- Solo cambiar el cron o una variable del servidor: corta el spam, pero nadie puede elegir.
- Reusar la "automatización de recupero" del panel: está ligada a una comisión, es del administrador y no por profesional.

## Decisiones del constructor
- El enlace del mail abre una página que pide confirmar: los antivirus abren enlaces solos y no deben silenciar nada.
- El conteo de recordatorios es propio, separado de los reintentos de pago.
