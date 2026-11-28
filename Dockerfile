# Imagem da aplicação (Spring Boot + front estático). Atrás do proxy Nginx e do Postgres, na rede privada
# da plataforma (ver docs/deploy.md). Bases fixadas por digest (cadeia de suprimentos, ADR-0004); o
# Dependabot não as atualiza: troque a tag e o digest juntos e rode o Trivy (workflow ci.yml).

FROM eclipse-temurin:21-jdk-alpine@sha256:c07bb82e004a166b5d3d63b84ad70e2e822f228505e2e0c0b8dfdc2890d22f13 AS build
WORKDIR /build

# Dependências antes do código: a camada só é refeita quando o pom muda.
COPY mvnw pom.xml ./
COPY .mvn .mvn
# O mvnw pode chegar com CRLF de uma cópia de trabalho do Windows.
RUN sed -i 's/\r$//' mvnw && chmod +x mvnw && ./mvnw -B -q dependency:go-offline

# Lint e testes rodam no CI; o Spotless compara com o Git (origin/main), que não existe aqui.
COPY src src
RUN ./mvnw -B -q package -DskipTests -Dspotless.check.skip=true -Dcheckstyle.skip=true \
    && mv target/registro-ponto-*.jar app.jar

FROM eclipse-temurin:21-jre-alpine@sha256:5d7689f47d670aca766b9503a70bccc2d73b4eb9221ae8f714ae958313c4ce70
RUN apk upgrade --no-cache \
    && addgroup -S app && adduser -S -G app -H -h /app app
WORKDIR /app
COPY --from=build --chown=app:app /build/app.jar app.jar
USER app

# A JVM respeita o limite de memória do contêiner; sem memória, morre e a plataforma reinicia.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"

# O IP do cliente vem do proxy (X-Real-IP), e só é aceito de quem conecta pela rede privada
# (10.x e fc00::/7), nunca de um cabeçalho vindo de fora. O limite de tentativas de login depende disto.
ENV SERVER_TOMCAT_REMOTEIP_REMOTE_IP_HEADER=X-Real-IP \
    SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES="10\.\d{1,3}\.\d{1,3}\.\d{1,3}|f[cd][0-9a-f]{2}:.*"

EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=90s --retries=3 \
    CMD wget -q -O /dev/null "http://127.0.0.1:${PORT:-8080}/actuator/health/readiness" || exit 1

ENTRYPOINT ["java", "-jar", "/app/app.jar"]
