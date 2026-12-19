# Deploy y operación

Sitio: Netlify publica `dist/` desde `main`, armado por `tools/build_public.py`.
API: `https://api.micuota.online`, un servidor EC2 con Docker (API, PostgreSQL y Caddy para HTTPS) creado por
`deploy/aws/stack.yml`. `render.yaml` queda como alternativa, sin uso.

Todo lo de esta página que toca un ambiente real necesita autorización. Las claves se cargan en el panel de cada
proveedor, nunca en el repositorio ni en un chat.

## Variables

| Variable | Dónde | Secreta | Si falta |
| --- | --- | --- | --- |
| `SPRING_PROFILES_ACTIVE=prod` | SSM o `compose.yml` | No | Usa H2 y acepta webhooks sin firma |
| `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` | SSM, generada | Sí | No arranca |
| `APP_AUTH_SESSION_SECRET` | SSM, generada | Sí | No arranca en `prod`. Cambiarla cierra todas las sesiones |
| `APP_BASE_URL`, `APP_FRONTEND_BASE_URL` | SSM o `compose.yml` | No | Links y webhooks apuntan mal |
| `MERCADOPAGO_WEBHOOK_SECRET` | SSM o `compose.yml` | Sí | **Ningún pago se acredita** |
| `MERCADOPAGO_CLIENT_ID`, `MERCADOPAGO_CLIENT_SECRET` | SSM o `compose.yml` | Sí | No hay conexión por OAuth ni comisión |
| `MERCADOPAGO_TEST_CLIENT_ID`, `MERCADOPAGO_TEST_CLIENT_SECRET`, `MERCADOPAGO_TEST_WEBHOOK_SECRET` | SSM | Sí | El modo prueba usa la aplicación real y Mercado Pago rechaza los pagos de prueba |
| `RESEND_API_KEY`, `MAIL_FROM` | SSM o `compose.yml` | Sí / No | No salen los códigos de acceso |
| `APP_MAIL_OPS_ALERT` | SSM o `compose.yml` | No | Nadie se entera de un cobro sin conciliar |
| `APP_CRM_API_KEY` | SSM o `compose.yml` | Sí | CRM cerrado (correcto si no se usa) |
| `APP_PLATFORM_ADMIN_PASSWORD` | SSM o `compose.yml` | Sí | No hay administrador |
| `APP_PROMETEO_API_KEY` | SSM o `compose.yml` | Sí | Sin pago desde el banco (apagado en el piloto) |
| `DB_POOL_MAX` (5), `JAVA_OPTS` | `compose.yml`, opcionales | No | Valores por defecto |
| `SMOKE_API_URL`, `SMOKE_SITE_URL` | Variables de GitHub | No | Monitoreo apagado |

Los secretos viven en SSM Parameter Store como `SecureString`, en `/micuota/NOMBRE`. Después de cambiar uno hay que
volver a desplegar.

## Sitio en AWS

`micuota.online` sale de CloudFront desde el 19/12/2026; Netlify queda unos días como respaldo. `deploy/aws/site.yml` (stack `micuota-sitio`, us-east-1) crea el
bucket privado, CloudFront, el certificado, los links cortos, los encabezados y el rol de publicación.

- **Publicar:** el workflow *Site* corre al integrar en `main`, o a mano desde Actions sobre `main`.
- **Variables de GitHub:** `SITE_BUCKET`, `SITE_DISTRIBUTION_ID`, `SITE_PUBLISH_ROLE`. No son secretas.
- **Links cortos y encabezados:** están en `site.yml` y en `netlify.toml`. Mientras convivan, cambiar los dos.
- **Cambiar `site.yml`** no se aplica solo: hay que actualizar el stack.
- **Probar sin tocar el DNS:**
  `curl --connect-to micuota.online:443:<dominio de CloudFront>:443 https://micuota.online/`
- **Volver atrás** una versión del sitio: revertir el commit en `main`.

## Desplegar

El sitio y la API cambian juntos: el formato del link de pago es nuevo. Un sitio viejo con API nueva no abre cobros.

1. CI en verde en `develop`, incluida la imagen Docker.
2. Respaldo de la base.
3. Si la URL de la API cambia, actualizarla en `micuota-config.js`, `chatbot.js`, `session-telemetry.js` y en la CSP de
   `netlify.toml`.
4. Pull request de `develop` a `main`. Al integrarlo, el workflow *Site* publica el sitio. La API se despliega a mano: Systems Manager →
   Session Manager → `micuota-api` → `sudo -i bash /opt/micuota/deploy/aws/deploy.sh main`.
5. `tests/smoke_public.sh <url-api> https://micuota.online`
6. Recorrido completo con una academia de prueba y Mercado Pago en modo prueba.

## Volver atrás

- **Sitio:** revertir el commit en `main`; el workflow *Site* publica la versión anterior.
- **API:** mismo comando con el commit anterior: `deploy.sh <sha>`. V17 solo agrega columnas y la versión anterior puede seguir escribiendo
  (probado). No hay que revertir la base.
- **Volver atrás los dos juntos.** Los links emitidos con el formato nuevo no abren en la versión anterior.
- No usar `flyway clean` ni `repair`.

## Respaldo y restauración

**Estado: procedimiento escrito, sin ejecutar.** Objetivo propuesto: perder como mucho 24 h de datos (RPO) y volver en
4 h (RTO). `backup.sh` guarda un respaldo por día en S3, cifrado, durante 30 días.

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
| Liveness falla | `docker compose logs api` y memoria en el servidor | Volver atrás si empezó con un deploy |
| Liveness bien, readiness mal | Base: disco lleno o sin conexiones | No reiniciar en cadena; revisar la base |
| Pagos que no se acreditan | Respuestas 4xx/5xx del webhook; secreto | Corregir el secreto; Mercado Pago reintenta |
| Cobro `MISMATCH` | Motivo e id de pago en el cobro | Comparar en Mercado Pago. No marcar pagado a mano sin mirar |
