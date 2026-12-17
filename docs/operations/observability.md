# Observabilidad

## Actuator

Prometheus:

```text
http://localhost:8080/actuator/prometheus
```

Health:

```text
http://localhost:8080/actuator/health
```

En producción se expone solo `/actuator/health` (sin detalle), con `/liveness` (proceso) y `/readiness` (proceso y
base). Prometheus y métricas quedan para el entorno local.

## Alertas

- Local: `monitoring/prometheus/alerts.yml` (API caída, webhook con errores, cobros sin conciliar, conexiones agotadas).
- Público: `.github/workflows/uptime.yml` corre `tests/smoke_public.sh` cada 30 minutos cuando existe la variable de
  repositorio `SMOKE_API_URL`. Los cobros sin conciliar llegan por mail una vez por día a `APP_MAIL_OPS_ALERT`.

## Prometheus

Local:

```text
http://localhost:9090
```

## Grafana

Local:

```text
http://localhost:3002
```

Credenciales por defecto:

```text
admin / admin123
```

## Metricas de negocio recomendadas

- pagos creados
- pagos exitosos
- pagos fallidos
- tasa de exito
- pagos vencidos
- recupero de mora
- tiempo a primer pago exitoso
- webhooks recibidos
- descalces de conciliacion

## Eventos como fuente de analitica

`payment_events` permite construir analitica por timeline, no solo por estado final.
