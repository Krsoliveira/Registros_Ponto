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

| Usuário | Senha | Perfil |
|---------|-------|--------|
| `admin` | `admin123` | Administrador |
| *(matrícula)* | *(matrícula, padrão)* | Funcionário (após cadastro) |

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

## CI/CD

Pipeline em [`.github/workflows/ci.yml`](.github/workflows/ci.yml):
- Dispara em push/PR para `main`, `developer` e branches `feat/**` / `fix/**` / `chore/**`
- JDK 21 (Temurin) + Maven Wrapper
- `./mvnw -B verify` com perfil `test` (H2)

---

## Roadmap (próximas ondas)

- [ ] Ponto em 1 toque + PWA instalável
- [ ] Correção de ponto pelo admin com auditoria
- [ ] Fix do banco de horas (não cobrar jornada incompleta)
- [ ] Front React/Vite (Onda 2)

---

## Licença

Projeto educacional / portfólio. Uso livre para demonstração.
