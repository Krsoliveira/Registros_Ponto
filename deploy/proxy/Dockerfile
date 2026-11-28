# Proxy reverso (Nginx) na frente da aplicação: único serviço com domínio público. Termina a conexão que a
# borda da plataforma entrega, devolve o IP real do cliente à aplicação, aplica limites e cabeçalhos de
# segurança e esconde o que não é público (ver docs/deploy.md e deploy/proxy/README.md).
#
# Variante -alpine-slim, fixada por digest (ADR-0004); o Dependabot não a atualiza (issue #116): troque a
# tag e o digest juntos e rode o Trivy. Versão: linha "stable" do Nginx.
FROM nginxinc/nginx-unprivileged:stable-alpine-slim@sha256:5d8bb9437d74a600ec5dbf90c035451c724dc33eac8d3a71078f6f8612c345f6

USER root
# A imagem base prende o pacote em "nginx=<versão>" no /etc/apk/world, e "apk upgrade" respeita a trava:
# sem o "add --upgrade nginx" o Nginx ficaria na versão do dia em que a base foi publicada, com as CVEs
# dela (o Trivy acusou 4 CRITICAL e 2 HIGH com correção em 1.30.7).
RUN apk upgrade --no-cache && apk add --no-cache --upgrade nginx

# Só estas variáveis entram na configuração (envsubst); nenhuma outra do ambiente vaza para o arquivo.
ENV NGINX_ENVSUBST_FILTER="^(PORT|APP_ENDERECO|BORDA_CONFIAVEL|NGINX_LOCAL_RESOLVERS)$" \
    NGINX_ENTRYPOINT_LOCAL_RESOLVERS=1 \
    PORT=8080 \
    BORDA_CONFIAVEL=127.0.0.1/32

COPY snippets/ /etc/nginx/snippets/
COPY templates/ /etc/nginx/templates/
COPY entrypoint.d/ /docker-entrypoint.d/
RUN chmod 0755 /docker-entrypoint.d/*.sh

USER 101

HEALTHCHECK --interval=30s --timeout=5s --start-period=15s --retries=3 \
    CMD wget -q -O /dev/null "http://127.0.0.1:${PORT}/healthz" || exit 1
