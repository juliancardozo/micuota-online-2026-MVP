# Conciliación

Un cobro de Mercado Pago se acredita solo si el pago leído de su API coincide en **referencia, importe, moneda y cuenta
que cobró**. El regreso del navegador no acredita nada.

| `reconciliationStatus` | Significado |
| --- | --- |
| `PENDING` | Sin pago todavía. |
| `MATCHED` | Pagado y verificado, o marcado pagado a mano. |
| `MISMATCH` | Lo tiene que mirar una persona. |

`reconciliationDetail` guarda `MOTIVO:idDePago`:

| Motivo | Qué pasó | Estado del cobro |
| --- | --- | --- |
| `AMOUNT_MISMATCH`, `CURRENCY_MISMATCH`, `COLLECTOR_MISMATCH` | El pago existe pero no coincide | No se acredita |
| `DUPLICATE_PAYMENT` | Segundo pago, o pago de un cobro ya marcado a mano | Queda pagado con el primero |
| `PARTIAL_REFUND` | Devolución parcial (`mpRefundedAmount`) | Sigue pagado |
| `REFUNDED`, `CHARGED_BACK` | Devolución total o contracargo | Deja de estar pagado, sin recordatorios al cliente |

Reglas: los webhooks del mismo cobro se procesan de a uno; una notificación más vieja que la última
(`date_last_updated`) se ignora; autorizar una suscripción no es un pago. La revisión diaria conserva los motivos.

Importes: `mpFeeAmount` es todo lo descontado al profesional, `mpApplicationFeeAmount` la parte de MiCuota y
`mpNetReceivedAmount` lo que recibió. `marketplaceFeeAmount` es lo **pedido**, no lo cobrado.

Pendiente: si un webhook se pierde, nadie consulta a Mercado Pago por su cuenta.
