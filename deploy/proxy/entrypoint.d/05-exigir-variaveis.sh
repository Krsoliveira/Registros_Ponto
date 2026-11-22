#!/bin/sh
# Falha na subida (e não no primeiro acesso) se faltar o endereço da aplicação.
set -eu

if [ -z "${APP_ENDERECO:-}" ]; then
    echo "APP_ENDERECO não definido (ex.: app.railway.internal:8080): o proxy não sobe sem a aplicação." >&2
    exit 1
fi
