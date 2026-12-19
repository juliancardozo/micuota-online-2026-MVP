#!/usr/bin/env bash
# Publica dist/ en S3 y vacia la cache de CloudFront. Uso: publish_site.sh <bucket> <id-distribucion>
set -euo pipefail
BUCKET="${1:?falta el bucket}"
DISTRIBUTION="${2:?falta la distribucion}"
# El navegador siempre revalida: un cambio se ve enseguida.
COPY=(aws s3 cp dist/ "s3://$BUCKET/" --recursive --only-show-errors --cache-control "public,max-age=0,must-revalidate")

python3 tools/build_public.py
"${COPY[@]}" --exclude '*.html' --exclude '*.css' --exclude '*.js' --exclude '*.txt'
# Los textos llevan la codificacion explicita; sin ella los acentos de los .txt se ven mal. Las paginas van al final.
for type in css:css js:javascript txt:plain html:html; do
  "${COPY[@]}" --exclude '*' --include "*.${type%%:*}" --content-type "text/${type##*:}; charset=utf-8"
done
# Ya esta todo subido: esto solo borra lo que dejo de publicarse.
aws s3 sync dist/ "s3://$BUCKET/" --delete --size-only --only-show-errors
aws cloudfront create-invalidation --distribution-id "$DISTRIBUTION" --paths '/*' --query Invalidation.Id --output text
