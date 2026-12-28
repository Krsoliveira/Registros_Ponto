#!/usr/bin/env bash
# DAST passivo: sobe PostgreSQL, aplicação e proxy descartáveis numa rede própria e roda o ZAP baseline
# (rastreia e analisa as respostas; não envia ataque). Uso: deploy/dast-passivo.sh <imagem-app> <imagem-proxy>
# Reprova com alerta de risco médio ou alto, ou se o ZAP tiver visitado páginas de menos (varredura
# verde sem cobertura não prova nada). Exceções em .zap/excecoes.txt. Não usa login: cobre só a parte pública.
set -euo pipefail

IMAGEM_APP="${1:?uso: dast-passivo.sh <imagem-da-app> <imagem-do-proxy>}"
IMAGEM_PROXY="${2:?uso: dast-passivo.sh <imagem-da-app> <imagem-do-proxy>}"
ZAP_IMAGEM="zaproxy/zap-stable@sha256:d0fa70b1d435b883ed66ab97f8b50a5406dc75e9fbaeef80a8884293c8f9437c"
# Piso de cobertura: caminhos distintos que o proxy respondeu com 200 durante a varredura.
MINIMO_DE_CAMINHOS=10
SUFIXO="$$"
REDE="dast-rede-$SUFIXO"
SUBREDE="10.213.79.0/24"
PG="dast-pg-$SUFIXO"
APP="dast-app-$SUFIXO"
PROXY="dast-proxy-$SUFIXO"
SENHA_DONO="dono-$(openssl rand -hex 8)"
SENHA_APP="app-$(openssl rand -hex 8)"
RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
SAIDA="$(mktemp -d)"
chmod 777 "$SAIDA" # o ZAP roda com outro usuário dentro do contêiner

limpar() {
  docker rm -f "$PROXY" "$APP" "$PG" >/dev/null 2>&1 || true
  docker network rm "$REDE" >/dev/null 2>&1 || true
}
trap limpar EXIT

docker network create --subnet "$SUBREDE" "$REDE" >/dev/null
docker run -d --name "$PG" --network "$REDE" -e POSTGRES_PASSWORD="$SENHA_DONO" postgres:17-alpine >/dev/null
until docker exec "$PG" pg_isready -U postgres -h 127.0.0.1 >/dev/null 2>&1; do sleep 1; done
docker exec "$PG" psql -U postgres -v ON_ERROR_STOP=1 -c \
  "CREATE ROLE registro_ponto_app LOGIN PASSWORD '$SENHA_APP' NOSUPERUSER NOCREATEDB NOCREATEROLE" >/dev/null

docker run -d --name "$APP" --network "$REDE" \
  -e JWT_SECRET="$(openssl rand -base64 48)" \
  -e ADMIN_SENHA_INICIAL="Admin-dast-$(openssl rand -hex 4)-Aa1" \
  -e DB_URL="jdbc:postgresql://$PG:5432/postgres?connectTimeout=5&socketTimeout=30" \
  -e DB_USER=registro_ponto_app -e DB_PASSWORD="$SENHA_APP" \
  -e DB_OWNER_USER=postgres -e DB_OWNER_PASSWORD="$SENHA_DONO" \
  "$IMAGEM_APP" >/dev/null
docker run -d --name "$PROXY" --network "$REDE" -e APP_ENDERECO="$APP:8080" "$IMAGEM_PROXY" >/dev/null

PRONTO=1
for _ in $(seq 1 120); do
  if docker exec "$PROXY" wget -q -O /dev/null "http://$APP:8080/actuator/health/readiness" 2>/dev/null; then PRONTO=0; break; fi
  sleep 1
done
if [ "$PRONTO" -ne 0 ]; then echo "A aplicação não ficou pronta."; docker logs "$APP" 2>&1 | tail -30; exit 1; fi

# -I: avisos não mudam o código de saída; quem julga é o relatório JSON. Código 3 é falha do próprio ZAP.
CODIGO=0
docker run --rm --network "$REDE" -v "$SAIDA:/zap/wrk:rw" "$ZAP_IMAGEM" \
  zap-baseline.py -t "http://$PROXY:8080" -j -I -J relatorio.json || CODIGO=$?
if [ "$CODIGO" -ne 0 ] || [ ! -s "$SAIDA/relatorio.json" ]; then
  echo "O ZAP não concluiu a varredura (código $CODIGO)."; exit 1
fi

CAMINHOS="$(docker logs "$PROXY" 2>/dev/null | grep '"status":200' | grep -o '"caminho":"[^"]*"' | sort -u)"
TOTAL="$(printf '%s\n' "$CAMINHOS" | grep -c . || true)"
echo "Caminhos distintos com 200: $TOTAL (mínimo: $MINIMO_DE_CAMINHOS)"
printf '%s\n' "$CAMINHOS"

python3 - "$SAIDA/relatorio.json" "$RAIZ/.zap/excecoes.txt" <<'PY'
import json, sys

relatorio, excecoes = sys.argv[1], sys.argv[2]
with open(excecoes, encoding="utf-8") as arquivo:
    ignorados = {linha.split()[0] for linha in arquivo if linha.strip() and not linha.startswith("#")}
RISCO_MINIMO = 2  # 0 informativo, 1 baixo, 2 médio, 3 alto
with open(relatorio, encoding="utf-8") as arquivo:
    alertas = [a for site in json.load(arquivo)["site"] for a in site["alerts"]]
graves = []
for alerta in sorted(alertas, key=lambda a: -int(a["riskcode"])):
    ref = alerta.get("alertRef", alerta["pluginid"])
    ignorado = ref in ignorados
    print(f"[{alerta['riskdesc']}] {ref} {alerta['name']} ({alerta['count']}x){' [exceção]' if ignorado else ''}")
    if int(alerta["riskcode"]) >= RISCO_MINIMO and not ignorado:
        graves.append(ref)
        for instancia in alerta["instances"][:3]:
            print(f"    {instancia['method']} {instancia['uri']} {instancia.get('evidence', '')[:120]}")
if graves:
    sys.exit(f"Reprovado: alertas de risco médio ou alto sem exceção: {', '.join(graves)}")
PY

if [ "$TOTAL" -lt "$MINIMO_DE_CAMINHOS" ]; then
  echo "Reprovado: a varredura cobriu pouco; um resultado sem alertas não vale."; exit 1
fi
echo "DAST passivo: tudo certo."
