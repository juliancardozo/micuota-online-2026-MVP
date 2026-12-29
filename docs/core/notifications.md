# Notificaciones

MiCuota usa notificaciones para cerrar el ciclo de cobro: enviar links, recordar pagos y alertar descalces.

## Email de cobro

Cuando se crea un pago con `payerEmail`, MiCuota envia un email con:

- concepto
- monto
- link de pago
- QR

El evento queda registrado como:

```text
PAYMENT_LINK_SENT
```

## Recordatorios

Estan **apagados por defecto**. Cada profesional los activa en Mi cuenta > Notificaciones y elige:

- frecuencia: una sola vez, cada 3 dias o una vez por semana
- casos: vencido, pendiente (un dia despues de crear el cobro) o rechazado

Reglas:

- Como maximo 3 por cobro, entre las 9 y las 20 h de Montevideo.
- Activar un caso rige desde ese momento: no se avisa por cobros que ya estaban asi.
- No se avisa si el pago esta en proceso, en revision o devuelto.
- "Olvidar recordatorio" en un cobro corta sus mails. El cliente tambien puede cortarlos desde el mail, y el profesional no puede reactivarlos.

Cada envio queda registrado como `REMINDER_SENT`.

## Alertas operativas

Si hay descalces de conciliacion, MiCuota puede enviar alerta a:

```properties
app.mail.ops-alert
```

## Canales futuros

- WhatsApp
- SMS
- Web push
- Integracion n8n
- Templates por vertical

## Principio

Cada comunicacion relevante debe producir un evento auditable para medir conversion y recupero.
