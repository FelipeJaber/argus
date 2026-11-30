# ---------- build: compila o jar com o Maven Wrapper do projeto ----------
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Dependências primeiro: ficam em cache enquanto o pom.xml não muda.
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B -ntp dependency:go-offline

COPY src/ src/
RUN ./mvnw -B -ntp package -DskipTests && cp target/argus-*.jar app.jar

# ---------- runtime: só a JRE e o jar, com usuário sem privilégios ----------
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN groupadd --system argus \
    && useradd --system --gid argus --home-dir /app --no-create-home argus \
    && mkdir -p /app/logs \
    && chown -R argus:argus /app

COPY --from=build --chown=argus:argus /workspace/app.jar app.jar

USER argus
EXPOSE 8080
ENV ACTIVE_PROFILE=prod

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
