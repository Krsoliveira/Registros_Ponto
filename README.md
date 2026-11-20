# PontoApp — Registro de Ponto

[![CI](https://github.com/Krsoliveira/Registros_Ponto/actions/workflows/ci.yml/badge.svg)](https://github.com/Krsoliveira/Registros_Ponto/actions/workflows/ci.yml)

Sistema de **registro de ponto** com autenticação JWT, máquina de estados de marcações (entrada → intervalo → saída), banco de horas e painel administrativo.

> Stack: **Java 21 · Spring Boot 4 · Spring Security · JPA · SQL Server · HTML/CSS/JS (PWA-ready)**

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
- **SQL Server** local com banco `RegistroPonto` (Integrated Security)  
  Ajuste [`src/main/resources/application.properties`](src/main/resources/application.properties) se necessário

### Subir a aplicação

```bash
# Windows
.\mvnw.cmd spring-boot:run

# Linux / macOS
./mvnw spring-boot:run
```

Abra: [http://localhost:8080](http://localhost:8080)

### Configuração e primeiro acesso

Segredos vêm só de variáveis de ambiente (modelo em [`.env.example`](.env.example)):

| Variável | Para quê | Obrigatória |
|----------|----------|-------------|
| `JWT_SECRET` | Assinatura dos tokens: Base64 de ao menos 32 bytes (`openssl rand -base64 48`) | Fora do perfil `dev` |
| `ADMIN_SENHA_INICIAL` | Senha do primeiro `admin`, usada só se ele ainda não existir | Fora do perfil `dev` |

- **Perfil `dev` (padrão, H2):** sem as variáveis, a aplicação gera uma chave JWT efêmera e uma senha aleatória para o `admin`, exibida **uma vez** no log de inicialização.
- **Qualquer outro perfil (ex.: `sqlserver`):** sem `JWT_SECRET`, a aplicação não sobe.
- Funcionários cadastrados recebem como senha inicial a própria matrícula (ver pendência de segurança no roadmap).

### Testes

```bash
# Usa H2 em memória (perfil test) — mesmo fluxo do CI
./mvnw -B verify
```

---

## Arquitetura (visão rápida)

```
Browser (static HTML/JS)
        │  JWT Bearer
        ▼
Controlador REST  →  Serviço (regras)  →  Repositório JPA  →  SQL Server
```

Pastas principais em `src/main/java/com/app/registro_ponto/`:
- `controlador/` — API HTTP
- `servico/` — regras de negócio (ponto, banco de horas, dashboard)
- `repositorio/` — acesso a dados
- `modelo/` — entidades
- `seguranca/` — JWT + filtro

---

## Fluxo Git (para contribuir e para recrutadores)

Usamos **trunk + feature branches** e **Conventional Commits**:

```
main          ← produção estável (só via PR verde)
  └── developer   ← integração contínua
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

1. Crie a branch a partir de `developer`
2. Abra PR para `developer` (ou `main` em hotfix)
3. Aguarde o **CI** (build + testes) passar
4. Merge com histórico legível — preferir **squash** em features pequenas

Detalhes: [CONTRIBUTING.md](CONTRIBUTING.md)

---

## Qualidade e CI/CD

Pipeline em [`.github/workflows/ci.yml`](.github/workflows/ci.yml), em todo push e PR:

| Job | O que barra |
|-----|-------------|
| Build & Test | Checkstyle (erros comuns), Spotless com google-java-format estilo AOSP nos arquivos alterados em relação à `main`, depois `./mvnw -B clean verify` (perfil `test`, H2) |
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
