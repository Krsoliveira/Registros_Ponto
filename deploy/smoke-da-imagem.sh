#!/usr/bin/env bash
# Teste de fumaça da imagem: sobe a aplicação com um PostgreSQL descartável, os dois papéis do banco e as
# variáveis de produção, e confere o que o deploy precisa. Uso: deploy/smoke-da-imagem.sh <imagem>
# Roda igual no CI e na máquina de quem desenvolve (precisa de Docker e curl).
set -euo pipefail

IMAGEM="${1:?uso: smoke-da-imagem.sh <imagem>}"
SUFIXO="$$"
REDE="smoke-rede-$SUFIXO"
REDE_FORA="smoke-fora-$SUFIXO"
PG="smoke-pg-$SUFIXO"
APP="smoke-app-$SUFIXO"
SENHA_DONO="dono-$(openssl rand -hex 8)"
SENHA_APP="app-$(openssl rand -hex 8)"
ADMIN_INICIAL="Admin-smoke-$(openssl rand -hex 4)-Aa1"
FALHAS=0

limpar() {
  docker rm -f "$APP" "$PG" >/dev/null 2>&1 || true
  docker network rm "$REDE" "$REDE_FORA" >/dev/null 2>&1 || true
}
trap limpar EXIT

conferir() { # descrição, status (0 = ok); nunca aborta, para o relatório sair completo
  if [ "$2" -eq 0 ]; then echo "OK     $1"; else echo "FALHOU $1"; FALHAS=$((FALHAS + 1)); fi
}

# Sub-rede 10.x, como a rede privada da plataforma: quem conecta de dentro dela é o "proxy" confiável.
docker network create --subnet 10.213.77.0/24 "$REDE" >/dev/null
# Rede fora da faixa confiável (172.x): quem chega por ela não é o proxy.
docker network create --subnet 172.29.77.0/24 "$REDE_FORA" >/dev/null
docker run -d --name "$PG" --network "$REDE" -e POSTGRES_PASSWORD="$SENHA_DONO" postgres:17-alpine >/dev/null
until docker exec "$PG" pg_isready -U postgres >/dev/null 2>&1; do sleep 1; done
sleep 2
docker exec "$PG" psql -U postgres -v ON_ERROR_STOP=1 -c \
  "CREATE ROLE registro_ponto_app LOGIN PASSWORD '$SENHA_APP' NOSUPERUSER NOCREATEDB NOCREATEROLE" >/dev/null

docker run -d --name "$APP" --network "$REDE" -p 127.0.0.1::8080 \
  -e JWT_SECRET="$(openssl rand -base64 48)" \
  -e ADMIN_SENHA_INICIAL="$ADMIN_INICIAL" \
  -e DB_URL="jdbc:postgresql://$PG:5432/postgres?connectTimeout=5&socketTimeout=30" \
  -e DB_USER=registro_ponto_app -e DB_PASSWORD="$SENHA_APP" \
  -e DB_OWNER_USER=postgres -e DB_OWNER_PASSWORD="$SENHA_DONO" \
  "$IMAGEM" >/dev/null
docker network connect "$REDE_FORA" "$APP"
BASE="http://127.0.0.1:$(docker port "$APP" 8080/tcp | head -1 | sed 's/.*://')"

PRONTO=1
for _ in $(seq 1 120); do
  if [ "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/actuator/health/readiness" || true)" = "200" ]; then PRONTO=0; break; fi
  docker inspect -f '{{.State.Running}}' "$APP" 2>/dev/null | grep -q true || break
  sleep 1
done
conferir "a aplicação fica pronta (readiness 200) com o papel restrito do banco" "$PRONTO"
if [ "$PRONTO" -ne 0 ]; then docker logs "$APP" 2>&1 | tail -30; exit 1; fi

CORPO="$(curl -s "$BASE/actuator/health/readiness")"
R=0; [ "$CORPO" = '{"status":"UP"}' ] || R=1; conferir "o readiness mostra só o status" $R

CAB="$(curl -si "$BASE/api/funcionarios" | tr -d '\r')"
R=0; echo "$CAB" | grep -qiE '^x-request-id: [0-9a-f-]{36}$' || R=1; conferir "a resposta traz X-Request-Id" $R

R=0; [ "$(curl -s -o /dev/null -w '%{http_code}' "$BASE/actuator/env")" != "200" ] || R=1; conferir "o Actuator não expõe /actuator/env" $R

LOGIN="$(curl -s -X POST "$BASE/api/auth/login" -H 'Content-Type: application/json' \
  -d "{\"login\":\"admin\",\"senha\":\"$ADMIN_INICIAL\"}")"
R=0; echo "$LOGIN" | grep -q '"precisaTrocarSenha":true' || R=1; conferir "o admin inicial entra e é obrigado a trocar a senha" $R

R=0; [ "$(docker exec "$APP" id -u)" != "0" ] || R=1; conferir "o processo não roda como root" $R

cliente() { # rede, ip-informado-em-X-Real-IP, login
  docker run --rm --network "$1" curlimages/curl:8.11.1 -s -o /dev/null -w '%{http_code}' -X POST     "http://$APP:8080/api/auth/login" -H 'Content-Type: application/json' -H "X-Real-IP: $2"     -d "{\"login\":\"$3\",\"senha\":\"errada-demais-1\"}" || true
}

# Quem conecta de fora da rede privada não pode escolher o próprio IP: variar X-Real-IP não zera o limite.
CODIGO=0
for i in 1 2 3 4 5 6; do CODIGO="$(cliente "$REDE_FORA" "203.0.113.$i" smoke-alvo)"; done
R=0; [ "$CODIGO" = "429" ] || R=1; conferir "X-Real-IP forjado de fora da rede privada é ignorado (6ª falha = 429, veio $CODIGO)" $R

# De dentro da rede privada (o papel do proxy Nginx), X-Real-IP vale: cada cliente tem o próprio limite.
for _ in 1 2 3 4 5; do cliente "$REDE" 198.51.100.10 smoke-proxy >/dev/null; done
SEXTA="$(cliente "$REDE" 198.51.100.10 smoke-proxy)"
OUTRO="$(cliente "$REDE" 198.51.100.20 smoke-proxy)"
R=0; { [ "$SEXTA" = "429" ] && [ "$OUTRO" = "401" ]; } || R=1
conferir "de dentro da rede privada, X-Real-IP vale: o cliente A é bloqueado (veio $SEXTA) e o B não (veio $OUTRO)" $R

if [ "$FALHAS" -eq 0 ]; then echo "Fumaça da imagem: tudo certo."; else echo "Fumaça da imagem: $FALHAS verificação(ões) falharam."; docker logs "$APP" 2>&1 | tail -20; exit 1; fi
