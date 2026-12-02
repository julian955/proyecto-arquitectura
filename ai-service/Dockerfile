FROM maven:3.9.11-eclipse-temurin-21 AS build
WORKDIR /app
COPY pom.xml .
COPY src ./src
RUN mvn -q verify

FROM eclipse-temurin:21-jre
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
USER 10001
HEALTHCHECK --interval=15s --timeout=3s --start-period=40s --retries=3 CMD curl -fsS http://localhost:${PORT:-8083}/actuator/health || exit 1
ENTRYPOINT ["java","-jar","/app/app.jar"]
