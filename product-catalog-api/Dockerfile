# Multi-stage, non-root. Build with `az acr build` (pay-as-you-go) or local `docker build` + push (free trial). See AZURE.md Step 2.
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src ./src
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:17-jre
RUN useradd -m -u 10001 app
WORKDIR /app
COPY --from=build /src/target/product-catalog-api-*.jar app.jar
USER 10001
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
