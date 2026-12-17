FROM maven:3.9-eclipse-temurin-25-alpine AS build
WORKDIR /src

# Dependencias en una capa aparte: solo se bajan de nuevo si cambia el pom.
COPY pom.xml /src/pom.xml
RUN mvn -B -ntp dependency:go-offline

COPY src /src/src
# Los tests corren en CI (mvn verify), antes del merge: la imagen no los repite.
RUN mvn -B -ntp -DskipTests package

FROM eclipse-temurin:25-jre
WORKDIR /app

COPY --from=build /src/target/micuota-mvp-backend-*.jar /app/app.jar
COPY docker-entrypoint.sh /app/docker-entrypoint.sh

RUN useradd --system --no-create-home micuota
USER micuota

EXPOSE 8080

ENTRYPOINT ["sh", "/app/docker-entrypoint.sh"]
