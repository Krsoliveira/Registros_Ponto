#!/usr/bin/env bash
# SBOM (CycloneDX JSON) de uma imagem já construída, com o mesmo Trivy fixado por digest do CI.
# Lista os componentes (bibliotecas Java de dentro do JAR e pacotes do Alpine), sem vulnerabilidades:
# o inventário é o que se guarda por versão; a varredura é feita à parte.
# Uso: deploy/gerar-sbom.sh <imagem> <arquivo-de-saída>. Roda igual no CI e na máquina de quem
# desenvolve (precisa de Docker e Python 3).
set -euo pipefail

IMAGEM="${1:?uso: gerar-sbom.sh <imagem> <arquivo-de-saída>}"
SAIDA="${2:?uso: gerar-sbom.sh <imagem> <arquivo-de-saída>}"
TRIVY="ghcr.io/aquasecurity/trivy:0.76.2@sha256:8f6bb947dbc528902e11f2f5be52f7b519f6a39d5d148f41166f2040499768fb"
# Volume com a base Java do Trivy: a segunda imagem do mesmo job não baixa de novo.
CACHE="${TRIVY_CACHE_VOLUME:-trivy-cache}"

# Git Bash no Windows converteria os caminhos do contêiner.
export MSYS_NO_PATHCONV=1

mkdir -p "$(dirname "$SAIDA")"
docker run --rm \
  -v /var/run/docker.sock:/var/run/docker.sock \
  -v "$CACHE":/root/.cache \
  "$TRIVY" image --format cyclonedx --no-progress --quiet "$IMAGEM" > "$SAIDA"

PYTHON="$(command -v python3 || command -v python)"
"$PYTHON" - "$SAIDA" "$IMAGEM" <<'PY'
import json
import sys

caminho, imagem = sys.argv[1], sys.argv[2]
with open(caminho, encoding="utf-8") as arquivo:
    sbom = json.load(arquivo)
if sbom.get("bomFormat") != "CycloneDX":
    sys.exit(f"{caminho}: não é um SBOM CycloneDX")
componentes = sbom.get("components", [])
if not componentes:
    sys.exit(f"{caminho}: SBOM sem componentes")
por_tipo = {}
for c in componentes:
    tipo = (c.get("purl") or "sem-purl").split("/")[0]
    por_tipo[tipo] = por_tipo.get(tipo, 0) + 1
resumo = ", ".join(f"{t}={n}" for t, n in sorted(por_tipo.items()))
print(f"SBOM de {imagem}: {len(componentes)} componentes ({resumo}) -> {caminho}")
PY
