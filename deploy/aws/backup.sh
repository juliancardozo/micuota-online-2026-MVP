#!/usr/bin/env bash
# Respaldo diario a S3 (cifrado por S3, se borra a los 30 dias). Lo llama cron en el servidor.
set -euo pipefail
file="$(mktemp)"
trap 'rm -f "$file"' EXIT
docker exec micuota-db-1 pg_dump -U micuota -Fc micuota > "$file"
aws s3 cp --quiet "$file" "s3://$(cat /etc/micuota-backup-bucket)/micuota-$(date -u +%Y%m%dT%H%M%SZ).dump"
