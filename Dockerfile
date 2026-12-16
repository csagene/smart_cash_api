# Stage 1: Build multi-module Maven project
FROM eclipse-temurin:21-jdk-alpine AS builder
WORKDIR /workspace

COPY .mvn .mvn
COPY mvnw.cmd pom.xml ./
COPY shared-common/pom.xml shared-common/pom.xml
COPY eureka-server/pom.xml eureka-server/pom.xml
COPY api-gateway/pom.xml api-gateway/pom.xml
COPY identity-scvd-service/pom.xml identity-scvd-service/pom.xml
COPY agent-service/pom.xml agent-service/pom.xml
COPY credit-orchestrator-service/pom.xml credit-orchestrator-service/pom.xml
COPY web-approval-otp-service/pom.xml web-approval-otp-service/pom.xml
COPY disbursement-service/pom.xml disbursement-service/pom.xml
COPY audit-reporting-service/pom.xml audit-reporting-service/pom.xml

RUN apk add --no-cache maven

COPY shared-common shared-common
COPY eureka-server eureka-server
COPY api-gateway api-gateway
COPY identity-scvd-service identity-scvd-service
COPY agent-service agent-service
COPY credit-orchestrator-service credit-orchestrator-service
COPY web-approval-otp-service web-approval-otp-service
COPY disbursement-service disbursement-service
COPY audit-reporting-service audit-reporting-service

ARG SERVICE_MODULE
RUN mvn -B -pl ${SERVICE_MODULE} -am -DskipTests package

# Stage 2: Minimal JRE 21 runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
ARG SERVICE_MODULE
COPY --from=builder /workspace/${SERVICE_MODULE}/target/*.jar app.jar

EXPOSE 8080 8081 8082 8083 8084 8085 8086 8761
ENTRYPOINT ["java", "-XX:+UseContainerSupport", "-XX:MaxRAMPercentage=75.0", "-jar", "/app/app.jar"]
