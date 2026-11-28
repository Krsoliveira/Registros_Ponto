#!/usr/bin/env bash
# Teste de fumaça do proxy: sobe PostgreSQL, a aplicação e o Nginx numa rede privada 10.x (como a da
# plataforma) e confere o que o proxy promete. Uso: deploy/smoke-do-proxy.sh <imagem-da-app> <imagem-do-proxy>
# Roda igual no CI e na máquina de quem desenvolve (precisa de Docker e openssl).
#
# Sem "set -e": cada verificação sempre reporta (OK/FALHOU) e o relatório sai completo.
set -uo pipefail

IMAGEM_APP="${1:?uso: smoke-do-proxy.sh <imagem-da-app> <imagem-do-proxy>}"
IMAGEM_PROXY="${2:?uso: smoke-do-proxy.sh <imagem-da-app> <imagem-do-proxy>}"
CURL_IMAGEM="curlimages/curl:8.11.1"
SUFIXO="$$"
REDE="smoke-proxy-rede-$SUFIXO"
SUBREDE="10.213.78.0/24"
PG="smoke-proxy-pg-$SUFIXO"
APP="smoke-proxy-app-$SUFIXO"
PROXY="smoke-proxy-nginx-$SUFIXO"
PROXY_FORA="smoke-proxy-fora-$SUFIXO"
SENHA_DONO="dono-$(openssl rand -hex 8)"
SENHA_APP="app-$(openssl rand -hex 8)"
# Domínio público do ambiente (em produção, o do serviço do proxy), usado na prova de CORS abaixo.
DOMINIO_PUBLICO="https://ponto.exemplo.com"
FALHAS=0

limpar() {
  docker rm -f "$PROXY" "$PROXY_FORA" "$APP" "$PG" >/dev/null 2>&1
  docker network rm "$REDE" >/dev/null 2>&1
}
trap limpar EXIT

conferir() { # descrição, status (0 = ok)
  if [ "$2" -eq 0 ]; then echo "OK     $1"; else echo "FALHOU $1"; FALHAS=$((FALHAS + 1)); fi
}

# Cliente dentro da rede privada: faz o papel da borda da plataforma, que fala com o proxy.
cliente() { docker run --rm --network "$REDE" "$CURL_IMAGEM" "$@"; }
codigo() { cliente -s -o /dev/null -w '%{http_code}' "$@"; }

docker network create --subnet "$SUBREDE" "$REDE" >/dev/null || exit 1
docker run -d --name "$PG" --network "$REDE" -e POSTGRES_PASSWORD="$SENHA_DONO" postgres:17-alpine >/dev/null || exit 1
until docker exec "$PG" pg_isready -U postgres >/dev/null 2>&1; do sleep 1; done
sleep 2
docker exec "$PG" psql -U postgres -v ON_ERROR_STOP=1 -c \
  "CREATE ROLE registro_ponto_app LOGIN PASSWORD '$SENHA_APP' NOSUPERUSER NOCREATEDB NOCREATEROLE" >/dev/null || exit 1

docker run -d --name "$APP" --network "$REDE" \
  -e JWT_SECRET="$(openssl rand -base64 48)" \
  -e ADMIN_SENHA_INICIAL="Admin-smoke-$(openssl rand -hex 4)-Aa1" \
  -e DB_URL="jdbc:postgresql://$PG:5432/postgres?connectTimeout=5&socketTimeout=30" \
  -e DB_USER=registro_ponto_app -e DB_PASSWORD="$SENHA_APP" \
  -e DB_OWNER_USER=postgres -e DB_OWNER_PASSWORD="$SENHA_DONO" \
  -e CORS_ORIGENS="$DOMINIO_PUBLICO" \
  "$IMAGEM_APP" >/dev/null || exit 1

# O proxy "da borda confiável" aceita X-Real-IP de quem está na rede privada; o outro não confia em ninguém.
docker run -d --name "$PROXY" --network "$REDE" -e APP_ENDERECO="$APP:8080" -e BORDA_CONFIAVEL="$SUBREDE" \
  "$IMAGEM_PROXY" >/dev/null || exit 1
docker run -d --name "$PROXY_FORA" --network "$REDE" -e APP_ENDERECO="$APP:8080" \
  "$IMAGEM_PROXY" >/dev/null || exit 1

PRONTO=1
for _ in $(seq 1 120); do
  if [ "$(codigo "http://$APP:8080/actuator/health/readiness")" = "200" ]; then PRONTO=0; break; fi
  docker inspect -f '{{.State.Running}}' "$APP" 2>/dev/null | grep -q true || break
  sleep 1
done
conferir "a aplicação fica pronta atrás do proxy" "$PRONTO"
if [ "$PRONTO" -ne 0 ]; then docker logs "$APP" 2>&1 | tail -30; exit 1; fi

P="http://$PROXY:8080"

# ── Subida e sondas ──
docker run --rm "$IMAGEM_PROXY" >/dev/null 2>&1; SEM_APP=$?
R=0; [ "$SEM_APP" -ne 0 ] || R=1; conferir "sem APP_ENDERECO o proxy recusa subir (falha rápida), saiu com $SEM_APP" $R
R=0; [ "$(codigo "$P/healthz")" = "200" ] || R=1; conferir "o proxy tem sonda própria (/healthz 200)" $R
R=0; [ "$(docker exec "$PROXY" id -u)" != "0" ] || R=1; conferir "o proxy não roda como root" $R

# ── O que o público não vê ──
R=0; [ "$(codigo "$P/actuator/env")" = "404" ] && [ "$(codigo "$P/actuator/health/readiness")" = "404" ] || R=1
conferir "pelo proxy, /actuator/** responde 404 (a saúde é da plataforma, pela rede privada)" $R

# ── Cabeçalhos de segurança, sem duplicar os da aplicação ──
CAB="$(cliente -si "$P/index.html" | tr -d '\r')"
R=0
[ "$(echo "$CAB" | grep -ci '^x-content-type-options:')" = "1" ] || R=1
[ "$(echo "$CAB" | grep -ci '^x-frame-options:')" = "1" ] || R=1
[ "$(echo "$CAB" | grep -ci '^permissions-policy:')" = "1" ] || R=1
[ "$(echo "$CAB" | grep -ci '^referrer-policy:')" = "1" ] || R=1
echo "$CAB" | grep -qi '^permissions-policy: geolocation=(self)' || R=1
[ "$(echo "$CAB" | grep -ci '^cross-origin-opener-policy: same-origin')" = "1" ] || R=1
[ "$(echo "$CAB" | grep -ci "^content-security-policy: .*frame-ancestors 'none'")" = "1" ] || R=1
conferir "cabeçalhos de segurança presentes, cada um uma vez só (inclui COOP e frame-ancestors da aplicação)" $R
R=0; echo "$CAB" | grep -qi '^cache-control: .*no-cache' || R=1
echo "$CAB" | grep -qi '^etag:' || R=1
conferir "o HTML sempre revalida (Cache-Control no-cache, ETag)" $R
CAB_API="$(cliente -si -X POST -H 'Content-Type: application/json' -H 'X-Real-IP: 198.51.100.90' -d '{"login":"smoke-cab","senha":"errada-demais-1"}' "$P/api/auth/login" | tr -d '\r')"
R=0; echo "$CAB_API" | grep -qi '^cache-control: .*no-store' || R=1
[ "$(echo "$CAB_API" | grep -ci '^x-content-type-options:')" = "1" ] || R=1
conferir "a API nunca é guardada (Cache-Control no-store) e leva os cabeçalhos pelo proxy" $R
# Só os cabeçalhos (-D - com o corpo descartado): o arquivo tem 200 KB e, no pipe, o grep -q o interromperia
# (com pipefail, o SIGPIPE seria lido como falha).
CAB_VENDOR="$(cliente -s -D - -o /dev/null "$P/vendor/chartjs-4.4.4/chart.umd.js" | tr -d '\r')"
R=0; echo "$CAB_VENDOR" | grep -q '^HTTP/[0-9.]* 200' || R=1
echo "$CAB_VENDOR" | grep -qi '^cache-control: .*immutable' || R=1
conferir "fontes, ícones e Chart.js saem do próprio domínio, versionados e em cache longo (CDN nunca)" $R
R=0; echo "$CAB" | grep -qi "^content-security-policy: .*script-src 'self'" || R=1
echo "$CAB" | grep -qi "^content-security-policy: .*unsafe-inline" && R=1
conferir "a CSP da aplicação passa pelo proxy inteira e sem unsafe-inline" $R
R=0; echo "$CAB" | grep -qi '^strict-transport-security:' && R=1
conferir "sem HTTPS confirmado pela borda, não há HSTS" $R
CAB_HTTPS="$(cliente -si -H 'X-Forwarded-Proto: https' "$P/index.html" | tr -d '\r')"
R=0; echo "$CAB_HTTPS" | grep -qi '^strict-transport-security: max-age=15552000$' || R=1
conferir "com X-Forwarded-Proto https, HSTS de seis meses (sem includeSubDomains)" $R
R=0; echo "$CAB" | grep -qiE '^server: nginx/' && R=1
conferir "a versão do Nginx não aparece" $R

# ── Limites ──
# O corpo vai pela entrada padrão: 70 KB como argumento estoura o limite de linha de comando do Windows.
COD_CORPO="$(head -c 70000 /dev/zero | tr '\0' 'a' | docker run --rm -i --network "$REDE" "$CURL_IMAGEM" \
  -s -o /dev/null -w '%{http_code}' -X POST -H 'Content-Type: application/json' --data-binary @- "$P/api/auth/login")"
R=0; [ "$COD_CORPO" = "413" ] || R=1
conferir "corpo acima de 64 KB é recusado com 413" $R
# Só os cabeçalhos (-D - com o corpo descartado) e filtrados a partir de uma variável: "grep -q" direto no
# pipe fecha a leitura no primeiro acerto, e com "pipefail" o processo anterior morre por SIGPIPE (flaky no CI).
CAB_GZIP="$(cliente -s -D - -o /dev/null -H 'Accept-Encoding: gzip' "$P/dashboard.html" | tr -d '\r')"
R=0; echo "$CAB_GZIP" | grep -qi '^content-encoding: gzip' || R=1
conferir "HTML grande sai comprimido (gzip)" $R

# ── CORS atrás do proxy ──
# O navegador, no domínio público, envia Origin em todo POST. Com CORS_ORIGENS vazio a aplicação nem aplica
# CORS (o front na mesma origem funciona); definida a lista, ela precisa incluir o domínio público, e
# qualquer outra origem leva 403. Medido: com a lista vazia, os dois casos abaixo voltam 401.
COD_ORIGEM_OK="$(codigo -X POST "$P/api/auth/login" -H 'Content-Type: application/json' -H "Origin: $DOMINIO_PUBLICO" -H 'X-Real-IP: 198.51.100.50' -d '{"login":"smoke-cors","senha":"errada-demais-1"}')"
COD_ORIGEM_ESTRANHA="$(codigo -X POST "$P/api/auth/login" -H 'Content-Type: application/json' -H 'Origin: https://outro.exemplo.com' -H 'X-Real-IP: 198.51.100.51' -d '{"login":"smoke-cors","senha":"errada-demais-1"}')"
R=0; { [ "$COD_ORIGEM_OK" = "401" ] && [ "$COD_ORIGEM_ESTRANHA" = "403" ]; } || R=1
conferir "CORS: o domínio público (em CORS_ORIGENS) chega à aplicação (veio $COD_ORIGEM_OK) e uma origem estranha leva 403 (veio $COD_ORIGEM_ESTRANHA)" $R

# ── Correlação com a aplicação ──
ID="$(cliente -si "$P/api/funcionarios" | tr -d '\r' | awk 'tolower($1)=="x-request-id:" {print $2}')"
LOGS_PROXY="$(docker logs "$PROXY" 2>&1)"
R=0; { [ -n "$ID" ] && echo "$LOGS_PROXY" | grep -q "\"requestId\":\"$ID\""; } || R=1
conferir "o log de acesso do proxy leva o X-Request-Id da aplicação (id $ID)" $R
LINHA="$(echo "$LOGS_PROXY" | grep '"logger_name":"nginx"' | tail -1)"
R=0; echo "$LINHA" | grep -q '^{.*}$' && ! echo "$LINHA" | grep -qiE 'authorization|bearer' || R=1
conferir "o log de acesso é JSON de uma linha, sem Authorization" $R

# ── IP do cliente ──
tentar() { # container-alvo-do-proxy, ip-informado, login
  codigo -X POST "http://$1:8080/api/auth/login" -H 'Content-Type: application/json' -H "X-Real-IP: $2" \
    -d "{\"login\":\"$3\",\"senha\":\"errada-demais-1\"}"
}
for _ in 1 2 3 4 5; do tentar "$PROXY" 198.51.100.10 smoke-borda >/dev/null; done
SEXTA="$(tentar "$PROXY" 198.51.100.10 smoke-borda)"
OUTRO="$(tentar "$PROXY" 198.51.100.20 smoke-borda)"
R=0; { [ "$SEXTA" = "429" ] && [ "$OUTRO" = "401" ]; } || R=1
conferir "borda confiável: o cliente A (X-Real-IP) é bloqueado (veio $SEXTA) e o B não (veio $OUTRO)" $R

ULTIMO=0
for i in 1 2 3 4 5 6; do ULTIMO="$(tentar "$PROXY_FORA" "203.0.113.$i" smoke-fora)"; done
R=0; [ "$ULTIMO" = "429" ] || R=1
conferir "origem não confiável: variar X-Real-IP não dá limite novo (6ª falha = 429, veio $ULTIMO)" $R

# ── Barreira do proxy em /api/auth/ (30/min, rajada de 10): muitas chamadas rápidas de um mesmo IP ──
URLS=""; for _ in $(seq 1 25); do URLS="$URLS http://$PROXY:8080/api/auth/login"; done
# shellcheck disable=SC2086
CODIGOS="$(cliente -s -o /dev/null -w '%{http_code}\n' -H 'X-Real-IP: 198.51.100.77' $URLS | tr '\n' ' ')"
R=0; echo "$CODIGOS" | grep -q '429' && echo "$CODIGOS" | grep -q '405' || R=1
conferir "limit_req em /api/auth/: as primeiras passam (405 da aplicação) e o excesso leva 429 do proxy" $R

if [ "$FALHAS" -eq 0 ]; then echo "Fumaça do proxy: tudo certo."; else echo "Fumaça do proxy: $FALHAS verificação(ões) falharam."; docker logs "$PROXY" 2>&1 | tail -15; exit 1; fi
