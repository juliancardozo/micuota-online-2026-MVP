# Deploy y operación

Sitio: Netlify publica `dist/` desde `main`, armado por `tools/build_public.py`. API: servicio `micuota-api` en Render
(`render.yaml`), con la base `micuota-postgres` en la misma región.

Todo lo de esta página que toca un ambiente real necesita autorización. Las claves se cargan en el panel de cada
proveedor, nunca en el repositorio ni en un chat.

## Variables

| Variable | Dónde | Secreta | Si falta |
| --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE=prod` | Render | No | Usa H2 y acepta webhooks sin firma |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | Render, desde la base | Sí | No arranca |
| `APP_AUTH_SESSION_SECRET` | Render, generada | Sí | No arranca en `prod`. Cambiarla cierra todas las sesiones |
| `APP_BASE_URL`, `APP_FRONTEND_BASE_URL` | Render | No | Links y webhooks apuntan mal |
| `MERCADOPAGO_WEBHOOK_SECRET` | Render | Sí | **Ningún pago se acredita** |
| `MERCADOPAGO_CLIENT_ID`, `MERCADOPAGO_CLIENT_SECRET` | Render | Sí | No hay conexión por OAuth ni comisión |
| `RESEND_API_KEY`, `MAIL_FROM` | Render | Sí / No | No salen los códigos de acceso |
| `APP_MAIL_OPS_ALERT` | Render | No | Nadie se entera de un cobro sin conciliar |
| `APP_CRM_API_KEY` | Render | Sí | CRM cerrado (correcto si no se usa) |
| `APP_PLATFORM_ADMIN_PASSWORD` | Render | Sí | No hay administrador |
| `APP_PROMETEO_API_KEY` | Render | Sí | Sin pago desde el banco (apagado en el piloto) |
| `DB_POOL_MAX` (5), `JAVA_OPTS` | Render, opcionales | No | Valores por defecto |
| `SMOKE_API_URL`, `SMOKE_SITE_URL` | Variables de GitHub | No | Monitoreo apagado |

## Desplegar

El sitio y la API cambian juntos: el formato del link de pago es nuevo. Un sitio viejo con API nueva no abre cobros.

1. CI en verde en `develop`, incluida la imagen Docker.
2. Respaldo de la base.
3. Si la URL de la API cambia, actualizarla en `micuota-config.js`, `chatbot.js`, `session-telemetry.js` y en la CSP de
   `netlify.toml`.
4. Pull request de `develop` a `main`. Al integrarlo, Netlify publica; Render despliega cuando CI pasa.
5. `tests/smoke_public.sh <url-api> https://micuota.online`
6. Recorrido completo con una academia de prueba y Mercado Pago en modo prueba.

## Volver atrás

- **Sitio:** Netlify → Deploys → último bueno → *Publish deploy*.
- **API:** Render → *Rollback* al deploy anterior. V17 solo agrega columnas y la versión anterior puede seguir escribiendo
  (probado). No hay que revertir la base.
- **Volver atrás los dos juntos.** Los links emitidos con el formato nuevo no abren en la versión anterior.
- No usar `flyway clean` ni `repair`.

## Respaldo y restauración

**Estado: procedimiento escrito, sin ejecutar.** Objetivo propuesto: perder como mucho 24 h de datos (RPO) y volver en
4 h (RTO), con un respaldo diario cifrado fuera de Render. Con base paga, Render ofrece volver a un punto de los últimos
3 días (plan Hobby).

Simulacro, siempre hacia una base **nueva y vacía**. Las URLs van en variables de entorno, sin escribirlas en la terminal:

```bash
PGDATABASE="$SOURCE_DATABASE_URL" pg_dump --format=custom --no-owner --file=micuota.dump
pg_restore --no-owner --exit-on-error --single-transaction --dbname="$RESTORE_DATABASE_URL" micuota.dump
```

Ejecutar en las dos bases y comparar; tiene que dar idéntico:

```sql
select currency, status, count(*), sum(amount), sum(net_amount_for_teacher) from payment_operations group by 1, 2 order by 1, 2;
select (select count(*) from tenants), (select count(*) from users), (select count(*) from payment_events);
select count(*) from payment_events e left join payment_operations p on p.id = e.operation_id where p.id is null; -- 0
select max(installed_rank) from flyway_schema_history where success;
```

Después arrancar la API contra la base restaurada, correr el smoke test y anotar cuánto tardó. Cifrar el archivo antes de
guardarlo y borrar la copia local.

## Incidentes

| Síntoma | Mirar | Hacer |
| --- | --- | --- |
| Liveness falla | Logs y memoria en Render | Volver atrás si empezó con un deploy |
| Liveness bien, readiness mal | Base: vencida, llena o sin conexiones | No reiniciar en cadena; revisar la base |
| Pagos que no se acreditan | Respuestas 4xx/5xx del webhook; secreto | Corregir el secreto; Mercado Pago reintenta |
| Cobro `MISMATCH` | Motivo e id de pago en el cobro | Comparar en Mercado Pago. No marcar pagado a mano sin mirar |
