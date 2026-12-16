# Stage 1: Build multi-module Maven project
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /workspace

COPY .mvn .mvn
COPY mvnw.cmd pom.xml ./
COPY smart-common/pom.xml smart-common/pom.xml
COPY smart-discovery/pom.xml smart-discovery/pom.xml
COPY smart-gateway/pom.xml smart-gateway/pom.xml
COPY smart-auth/pom.xml smart-auth/pom.xml
COPY smart-credit/pom.xml smart-credit/pom.xml
COPY smart-payments/pom.xml smart-payments/pom.xml

RUN apk add --no-cache maven

COPY smart-common smart-common
COPY smart-discovery smart-discovery
COPY smart-gateway smart-gateway
COPY smart-auth smart-auth
COPY smart-credit smart-credit
COPY smart-payments smart-payments

ARG SERVICE_MODULE
RUN mvn -B -pl ${SERVICE_MODULE} -am -DskipTests package

# Stage 2: Minimal JRE 21 runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
ARG SERVICE_MODULE
COPY --from=builder /workspace/${SERVICE_MODULE}/target/*.jar app.jar

EXPOSE 8080 8081 8082 8083 8761
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
