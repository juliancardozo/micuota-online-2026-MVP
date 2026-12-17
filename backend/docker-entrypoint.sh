#!/bin/sh
# Render entrega la base como postgresql://usuario:clave@host:puerto/base. JDBC necesita jdbc:postgresql://host:puerto/base
# y usuario y clave aparte (DB_USERNAME, DB_PASSWORD), para que la clave no quede en la URL ni en los logs.
set -eu

case "${DB_URL:-}" in
  postgres://*|postgresql://*)
    address="${DB_URL#*://}"
    DB_URL="jdbc:postgresql://${address##*@}"
    export DB_URL
    ;;
esac

# Limites pensados para 512 MB. Sin ellos la JVM usa 25% de la memoria para heap y no limita metaspace.
exec java ${JAVA_OPTS:--XX:MaxRAMPercentage=50 -XX:MaxMetaspaceSize=160m -XX:+UseSerialGC -XX:+ExitOnOutOfMemoryError} -jar "${APP_JAR:-/app/app.jar}"
