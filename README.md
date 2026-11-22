# PontoApp — Registro de Ponto

[![CI](https://github.com/Krsoliveira/Registros_Ponto/actions/workflows/ci.yml/badge.svg)](https://github.com/Krsoliveira/Registros_Ponto/actions/workflows/ci.yml)

Sistema de **registro de ponto** com autenticação JWT, máquina de estados de marcações (entrada → intervalo → saída), banco de horas e painel administrativo.

> Stack: **Java 21 · Spring Boot 4 · Spring Security · JPA · PostgreSQL · Flyway · HTML/CSS/JS (PWA-ready)**

---

## Funcionalidades

| Perfil | O que faz |
|--------|-----------|
| **Funcionário** | Bater ponto com tipos válidos, GPS/local, acompanhar banco de horas e compensações |
| **Admin** | Dashboard operacional, cadastro de funcionários e cargos, relatório por matrícula/período |

---

## Como rodar localmente

### Pré-requisitos
- JDK **21+**
- Maven Wrapper (`mvnw` / `mvnw.cmd`) — já no repositório
- **Docker** (Docker Desktop no Windows): em dev o PostgreSQL 17 sobe sozinho pelo [`compose.yaml`](compose.yaml)
- Um arquivo `.env` na raiz com `DB_PASSWORD` (copie [`.env.example`](.env.example); o `.env` não vai para o Git)

### Subir a aplicação

```bash
# Windows
.\mvnw.cmd spring-boot:run

# Linux / macOS
./mvnw spring-boot:run
```

Na primeira vez o Docker baixa a imagem do PostgreSQL; depois a subida leva alguns segundos. O banco usa
uma porta aleatória no localhost (não colide com outro PostgreSQL na 5432); para outra ferramenta, descubra
com `docker compose port postgres 5432`. Os dados ficam no volume `pgdata` entre reinícios; para recomeçar
do zero, `docker compose down -v`.

Abra: [http://localhost:8080](http://localhost:8080)

### Banco de dados

O schema vem **só das migrações do Flyway** em [`src/main/resources/db/migration`](src/main/resources/db/migration),
e o Hibernate apenas confere o mapeamento (`ddl-auto=validate`). Migração aplicada nunca é editada: mudança
nova entra em um arquivo `V2__...sql`, `V3__...sql`. Fora do perfil `dev`, informe `DB_URL`, `DB_USER` e
`DB_PASSWORD` (papel restrito `registro_ponto_app`) e `DB_OWNER_USER`/`DB_OWNER_PASSWORD` (dono, só para o
Flyway); sem o papel restrito a aplicação **recusa subir**. Ver
[`docs/operacao/papeis-do-banco.md`](docs/operacao/papeis-do-banco.md). O suporte a SQL Server foi removido
(continua no histórico do Git).

### Configuração e primeiro acesso

Segredos vêm só de variáveis de ambiente (modelo em [`.env.example`](.env.example)):

| Variável | Para quê | Obrigatória |
|----------|----------|-------------|
| `JWT_SECRET` | Assinatura dos tokens: Base64 de ao menos 32 bytes (`openssl rand -base64 48`) | Fora do perfil `dev` |
| `ADMIN_SENHA_INICIAL` | Senha do primeiro `admin`, usada só se ele ainda não existir | Fora do perfil `dev` |

- **`./mvnw spring-boot:run` (perfil `dev`):** PostgreSQL pelo Docker Compose; sem as variáveis, a aplicação gera uma chave JWT efêmera e uma senha aleatória para o `admin`, exibida **uma vez** no log de inicialização.
- **Produção (`java -jar` sem perfil, ou qualquer perfil que não seja `dev`):** não existe perfil padrão. Sem `JWT_SECRET`, `ADMIN_SENHA_INICIAL` (no primeiro uso) e `DB_URL`/`DB_USER`/`DB_PASSWORD`, a aplicação não sobe; nenhum atalho de desenvolvimento vale.
- **Senha inicial:** sem senha informada, o cadastro gera uma provisória aleatória (12 caracteres), mostrada ao RH **uma única vez**; o funcionário a troca no primeiro acesso (a API recusa tudo até a troca). Redefinição pelo RH também gera senha provisória e derruba os tokens da conta. Política da senha: mínimo de 10 caracteres, máximo de 72 bytes, diferente do login e da matrícula, fora de uma lista de senhas comuns; sem regras de composição.

### Listagens

Toda listagem tem teto de tamanho (200). O corpo continua sendo o array de sempre; `pagina` (a partir de 0) e `tamanho` são opcionais e o total vem no cabeçalho `X-Total-Count` (exposto também a origens liberadas por CORS). Vale para `GET /api/funcionarios`, `GET /api/cargos` e `GET /api/ponto/registros`; as listas do auditor devolvem `{itens, pagina, tamanho, total, totalPaginas}`. O resumo (`/api/ponto/resumo?filtro=custom`) aceita no máximo 366 dias. Os testes de integração contam os comandos SQL de cada listagem com poucos e com muitos funcionários e falham se o número crescer (N+1).

### Imagem Docker

O `Dockerfile` gera a imagem da aplicação (bases fixadas por digest, usuário não root, sem segredo na imagem).
`docker build -t registro-ponto:local .` e `deploy/smoke-da-imagem.sh registro-ponto:local` sobem a imagem com
um PostgreSQL descartável e os dois papéis do banco, e conferem saúde, `X-Request-Id`, troca obrigatória da senha
inicial e o IP do cliente atrás de proxy (o CI roda o mesmo script e o Trivy). O IP do cliente só é aceito de
`X-Real-IP` quando a conexão vem da rede privada (`10.x`); ver o `Dockerfile`.

### Deploy

Publicação no Railway (staging e produção, domínio próprio): [`docs/deploy.md`](docs/deploy.md).

### Proxy reverso

Em produção o único serviço público é um Nginx (`deploy/proxy/`), na frente da aplicação e do banco, que ficam na
rede privada. Ele devolve o IP real do cliente (só da borda confiável), limita corpo e prazos, esconde o
`/actuator`, aplica os cabeçalhos de segurança e escreve o log de acesso em JSON com o `X-Request-Id` da aplicação.
`deploy/smoke-do-proxy.sh <imagem-da-app> <imagem-do-proxy>` prova tudo isso com os contêineres reais (o CI roda o
mesmo script e o Trivy).

### Logs e saúde

Em produção o log sai em JSON (uma linha por evento, em stdout); no perfil `dev`, em texto. Toda resposta traz
`X-Request-Id`, o mesmo valor presente em todas as linhas de log da requisição. Senha, token, CPF, login digitado
e coordenada nunca entram no log (um teste vigia). As sondas `/actuator/health/liveness` e
`/actuator/health/readiness` (esta confere o banco) são abertas e só mostram o status. Detalhes em
[`docs/operacao/logs.md`](docs/operacao/logs.md).

### Testes

```bash
# Os testes de integração sobem um PostgreSQL de verdade (Testcontainers): o Docker precisa estar rodando
./mvnw -B verify
```

---

## Arquitetura (visão rápida)

```
Browser (static HTML/JS)
        │  JWT Bearer
        ▼
Controlador REST  →  Serviço (regras)  →  Repositório JPA  →  PostgreSQL
```

Pastas principais em `src/main/java/com/app/registro_ponto/`:
- `controlador/` — API HTTP
- `servico/` — regras de negócio (ponto, banco de horas, dashboard)
- `repositorio/` — acesso a dados
- `modelo/` — entidades
- `seguranca/` — JWT + filtro

---

## Fluxo Git (para contribuir e para recrutadores)

Usamos **`develop` + `main` + feature branches** e **Conventional Commits**. A `develop` publica o
ambiente de **staging**; a `main` publica a **produção**. Toda mudança passa pelo staging antes da release.

```
main          ← produção (só recebe release da develop, via PR verde)
  └── develop     ← integração e staging
        ├── feat/nome-curto
        ├── fix/nome-curto
        └── chore/nome-curto
```

Exemplos de commit:
```
feat: filtro de período personalizado no relatório
fix: saldo do banco não cobrar dia incompleto
chore: adicionar pipeline CI com GitHub Actions
```

1. Crie a branch a partir da `develop` atualizada
2. Abra PR para a `develop` (um PR por issue, com `Closes #N`)
3. Aguarde o **CI** (build + testes + segurança) passar
4. Merge com **merge commit**, nunca squash (ADR-0005)
5. Release: PR `develop` → `main`, também com merge commit, depois de validar no staging

Detalhes: [CONTRIBUTING.md](CONTRIBUTING.md)

---

## Qualidade e CI/CD

Pipeline em [`.github/workflows/ci.yml`](.github/workflows/ci.yml), em todo push e PR:

| Job | O que barra |
|-----|-------------|
| Build & Test | Checkstyle (erros comuns), Spotless com google-java-format estilo AOSP nos arquivos alterados em relação à `main`, depois `./mvnw -B clean verify` (perfil `test`, PostgreSQL via Testcontainers) |
| Secrets (Gitleaks) | Segredo no histórico inteiro; `.gitleaks-baseline.json` guarda só o segredo JWT antigo, já descartado |
| SAST (Semgrep) | Regras `p/java` e `p/owasp-top-ten`; actions fixadas por SHA |

- **Dependências:** workflow semanal [`auditoria-dependencias.yml`](.github/workflows/auditoria-dependencias.yml) (OWASP Dependency-Check, reprova com CVSS ≥ 7) e Dependabot para Maven e Actions.
- **Hook local (uma vez por clone):** `git config core.hooksPath .githooks`. Roda Gitleaks nos arquivos em commit e `./mvnw validate`. Requer o [gitleaks](https://github.com/gitleaks/gitleaks) instalado.
- **Formatar antes de commitar:** `./mvnw spotless:apply`.
- **Proteção da `main`:** PR obrigatório e os checks `Build & Test`, `SAST (Semgrep)` e `Secrets (Gitleaks)` precisam passar antes do merge, inclusive para administradores; sem push direto, force push ou deleção. O CodeQL não está disponível: o repositório é privado e o GitHub Code Security exige plano Team ou Enterprise, por isso o SAST usa Semgrep.

---

## Roadmap (próximas ondas)

- [ ] Trocar a senha inicial do funcionário (hoje = matrícula) por troca obrigatória no primeiro acesso

- [ ] Ponto em 1 toque + PWA instalável
- [ ] Correção de ponto pelo admin com auditoria
- [ ] Fix do banco de horas (não cobrar jornada incompleta)
- [ ] Front React/Vite (Onda 2)

---

## Licença

Projeto educacional / portfólio. Uso livre para demonstração.
