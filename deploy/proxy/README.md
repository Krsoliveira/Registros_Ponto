# Proxy reverso (Nginx)

Único serviço com domínio público. A aplicação e o banco ficam só na rede privada. Decisão e plano na issue #95;
guia de operação em `docs/deploy.md` (PR 3 da #95).

## Variáveis

| Variável | Obrigatória | Para quê |
|---|---|---|
| `APP_ENDERECO` | sim (sem ela o proxy **recusa subir**) | `host:porta` da aplicação na rede privada, ex.: `app.railway.internal:8080` |
| `PORT` | não (padrão 8080) | Porta em que o proxy escuta; a plataforma informa |
| `BORDA_CONFIAVEL` | não (padrão `127.0.0.1/32`) | CIDR de quem pode informar o IP do cliente em `X-Real-IP` (a borda da plataforma). O padrão não confia em ninguém: o limite de login fica compartilhado, nunca forjável. Medir a faixa real nos logs do ambiente antes de configurar |

## CORS atrás do proxy

O proxy não mexe em CORS. Na aplicação, `CORS_ORIGENS` vazio significa "sem CORS" (o front servido pela própria
aplicação funciona); se a lista for definida, **precisa incluir o domínio público** (ex.:
`https://ponto.krsoliveira.com.br`), senão o POST do próprio front leva 403. O `Host` que a aplicação vê é o dela
mesma (`$proxy_host`), não o escrito pelo cliente.

## O que o proxy faz

- IP do cliente: `X-Real-IP` só da `BORDA_CONFIAVEL`; para a aplicação vai um único `X-Real-IP` e um único `X-Forwarded-For`, nunca os do cliente. A aplicação, por sua vez, só aceita esse IP de conexões da rede privada (ver o `Dockerfile` da raiz).
- Limites: corpo de 64 KB (erro 413), 5 s para conectar e 30 s para ler, e `limit_req` em `/api/auth/` (30 por minuto por IP, rajada de 10) como barreira antes do limitador de login da aplicação, que é o que vale.
- `/actuator/**` responde 404 ao público; a saúde da aplicação é da plataforma, pela rede privada. `/healthz` é a sonda do próprio proxy.
- Cabeçalhos de segurança num lugar só (`snippets/cabecalhos-de-seguranca.conf`); HSTS de seis meses só quando a borda confirma HTTPS. A Content-Security-Policy entra com as issues #102 e #111.
- Log de acesso em JSON no stdout, só com o caminho (sem query) e o `requestId` devolvido pela aplicação.

## Verificar

```bash
docker build -t registro-ponto:local . && docker build -t registro-ponto-proxy:local deploy/proxy
deploy/smoke-do-proxy.sh registro-ponto:local registro-ponto-proxy:local
```

Ao trocar a base: tag e digest juntos, `--no-cache` e Trivy verde. A base prende o pacote `nginx` em uma versão
no `/etc/apk/world`; por isso o `Dockerfile` usa `apk add --upgrade nginx`.
