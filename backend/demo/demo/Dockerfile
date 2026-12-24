# ==========================================
# STAGE 1 - Compilazione applicazione
# ==========================================

FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

# Copia configurazione Maven
COPY pom.xml .

# Download delle dipendenze
RUN mvn -B dependency:go-offline

# Copia codice sorgente
COPY src ./src

# Compilazione ed esecuzione dei test
RUN mvn -B clean package


# ==========================================
# STAGE 2 - Esecuzione applicazione
# ==========================================

FROM eclipse-temurin:21-jre-jammy

WORKDIR /app

# Installazione curl per healthcheck
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

# Creazione utente applicativo
RUN groupadd --system spring \
    && useradd --system --gid spring spring \
    && chown spring:spring /app

# Copia del file JAR compilato
COPY --from=build /app/target/*.jar app.jar

USER spring

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "app.jar"]