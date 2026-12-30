FROM eclipse-temurin:21-jdk AS builder

WORKDIR /app

COPY . .

RUN chmod +x mvnw
RUN ./mvnw clean package -DskipTests -Pstandalone


FROM eclipse-temurin:21-jre

WORKDIR /app

# The dev backend locates the agent fat jar in uop-agent-sdk/target
# (see DevController#resolveAgentJar) and spawns it to collect observations.
RUN mkdir -p /app/uop-agent-sdk/target
COPY --from=builder /app/uop-agent-sdk/target/*-standalone.jar /app/uop-agent-sdk/target/
COPY --from=builder /app/install-agent.sh /app/install-agent.sh
COPY --from=builder /app/uop-backend/target/*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java","-jar","app.jar"]
