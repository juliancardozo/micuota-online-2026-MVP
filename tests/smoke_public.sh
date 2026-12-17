#!/usr/bin/env bash
# Smoke test de solo lectura: no crea datos ni necesita credenciales.
# Uso: tests/smoke_public.sh <url-api> [url-sitio]
set -uo pipefail
API="${1:?Uso: smoke_public.sh <url-api> [url-sitio]}"
SITE="${2:-}"
failures=0

check() { # descripcion, codigo esperado, url, [curl args]
  local description="$1" expected="$2" url="$3"; shift 3
  local code
  code="$(curl -s -o /dev/null -m 200 -w '%{http_code}' "$@" "$url")"
  if [[ "$code" == "$expected" ]]; then echo "ok    $description ($code)"; else echo "FALLA $description: esperaba $expected, dio $code"; failures=$((failures + 1)); fi
}

check "API viva"                              200 "$API/actuator/health/liveness"
check "API con base de datos"                 200 "$API/actuator/health/readiness"
check "Sin sesion no hay cobros"              400 "$API/api/backoffice/payments" -H "X-Auth-Token: invalido"
check "Cobro por numero no se puede abrir"    400 "$API/api/public/payments/1"
check "Webhook sin firma rechazado"           400 "$API/api/callbacks/mercadopago" -X POST -H "Content-Type: application/json" -d '{"type":"payment","data":{"id":"1"}}'
check "CRM no acepta la clave de desarrollo"  400 "$API/api/crm/leads" -H "Authorization: Bearer micuota-crm-dev-key"
check "Origen ajeno rechazado"                403 "$API/api/public/platform" -H "Origin: https://ajeno.example"
if curl -s -m 60 "$API/actuator/health" | grep -qE 'PostgreSQL|diskSpace'; then echo "FALLA health expone detalles internos"; failures=$((failures + 1)); else echo "ok    health sin detalles internos"; fi

if [[ -n "$SITE" ]]; then
  for page in / /cuenta.html /profesor.html /pago.html /app.js; do check "Sitio $page" 200 "$SITE$page"; done
  for private in /README.md /render.yaml /docker-compose.yml /backend/pom.xml /docs/index.md; do check "No publicado $private" 404 "$SITE$private"; done
fi

echo "Fallas: $failures"
exit "$((failures > 0))"
