# Pagos publicos

Los endpoints publicos permiten que el alumno o paciente vea y complete un pago sin iniciar sesion.

## Ver pago

```http
GET /api/public/payments/{publicToken}
```

`publicToken` es el código opaco que devuelve la API al crear el cobro. Con el número de cobro responde 400:
así nadie puede recorrer cobros ajenos.

Respuesta:

```json
{
  "operationId": 123,
  "professionalName": "Paula Gomez",
  "description": "Clase individual",
  "amount": 1200.00,
  "currency": "UYU",
  "flowType": "ONE_TIME",
  "provider": "MERCADOPAGO",
  "status": "CREATED",
  "checkoutUrl": "https://www.mercadopago.com/...",
  "transferAlias": "micuota.paula",
  "transferBankName": "Banco Demo"
}
```

## Experiencia web

El frontend usa:

```text
/pago.html?c={publicToken}
```

## Recomendaciones

- Mostrar estado claro.
- Mantener boton de pago visible en mobile.
- Si el estado es `SUCCESS`, evitar reabrir checkout.
- Si el estado es `FAILURE`, permitir retomar o solicitar nuevo link.
