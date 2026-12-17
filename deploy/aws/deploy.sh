#!/usr/bin/env bash
# Despliega una rama o commit (por defecto main). Corre en el servidor como root: deploy.sh [ref]
set -euo pipefail
REF="${1:-main}"
APP=/opt/micuota
SSM_PATH=/micuota/
compose() { docker compose -f "$APP/deploy/aws/compose.yml" "$@"; }

create_if_missing() { # genera el secreto la primera vez y no lo cambia nunca mas
  aws ssm get-parameter --name "$SSM_PATH$1" >/dev/null 2>&1 ||
    aws ssm put-parameter --name "$SSM_PATH$1" --type SecureString --value "$(openssl rand -hex 24)" >/dev/null
}
create_if_missing DB_PASSWORD
create_if_missing APP_AUTH_SESSION_SECRET
create_if_missing APP_PLATFORM_ADMIN_PASSWORD

parameters="$(aws ssm get-parameters-by-path --path "$SSM_PATH" --with-decryption --output json |
  jq -r --arg path "$SSM_PATH" '.Parameters[] | (.Name | ltrimstr($path)) + "=" + .Value')"
while IFS= read -r parameter; do export "${parameter?}"; done <<< "$parameters"

git -C "$APP" fetch --quiet origin "$REF"
git -C "$APP" checkout --quiet --detach FETCH_HEAD
compose up -d --build --remove-orphans
docker image prune -f >/dev/null

for _ in $(seq 1 60); do
  if compose exec -T caddy wget -qO- http://api:8080/actuator/health/readiness; then
    echo " listo: $(git -C "$APP" rev-parse --short HEAD)"
    exit 0
  fi
  sleep 3
done
echo "La API no quedo lista" >&2
exit 1
