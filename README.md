# PontoApp — Registro de Ponto

Como manter o ponto de uma equipe confiável e auditável quando uma marcação precisa ser corrigida? O PontoApp preserva o registro original, identifica os ajustes e permite conferir a integridade da cadeia de marcações.

O sistema foi desenvolvido com referência aos requisitos do REP-P. **Não afirma conformidade legal.** As decisões e pendências estão descritas na [documentação do projeto](docs/specs/2026-11-rep-p-registro-imutavel.md).

![Fluxo demonstrativo de marcação e relatório](docs/imagens/fluxo.gif)

*Demonstração local da interface com respostas e dados fictícios.*

### Veja o sistema em uso

| Funcionário | RH |
|---|---|
| ![Tela de marcação](docs/imagens/funcionario.png) | ![Tratamento de marcações pelo RH](docs/imagens/rh.png) |
| Auditor | Espelho mensal |
| ![Consulta e conferência da cadeia pelo auditor](docs/imagens/auditor.png) | [![Primeira página do espelho](docs/imagens/espelho.png)](docs/imagens/espelho-demo.pdf) |

As telas usam respostas fictícias locais. O [PDF demonstrativo](docs/imagens/espelho-demo.pdf) foi gerado pelo renderizador do sistema. A demonstração não publica credenciais.

[![CI](https://github.com/Krsoliveira/Registros_Ponto/actions/workflows/ci.yml/badge.svg)](https://github.com/Krsoliveira/Registros_Ponto/actions/workflows/ci.yml)

Sistema de **controle de ponto eletrônico** para equipes de 30 ou mais pessoas, modelado a partir dos requisitos
do **REP-P** (registro de ponto por programa, Portaria MTP 671/2021): cada marcação é numerada, encadeada por hash e
**imutável no banco**, com trilha de auditoria e um perfil de auditor somente leitura.

> Stack: **Java 21 · Spring Boot 4.1 · Spring Security 7 (JWT) · JPA/Hibernate 7 · PostgreSQL 17 · Flyway ·
> HTML/CSS/JS puro · Nginx · Docker · Railway**

**Situação:** o **staging** no Railway foi religado em 15/12/2026 (publica a cada merge na `develop`); a **produção** segue
**desligada** desde 02/12/2026 (deploys removidos; serviços, domínios e volumes preservados). Ver
[`docs/deploy.md`](docs/deploy.md#13-desligar-e-religar-os-ambientes). O projeto segue os requisitos do REP-P, mas **não afirma conformidade legal**: comprovante e arquivos
fiscais assinados, decisões sobre geolocalização (LGPD) e a regra definitiva de ajuste de marcações dependem de
validação jurídica (ver [Próximos passos](#próximos-passos)).

---

## O que distingue o projeto

- **Marcação que não se altera:** o papel de banco da aplicação não tem `UPDATE` nem `DELETE` nas marcações, e um
  gatilho recusa a alteração até para o dono do banco. A aplicação **recusa subir** se o papel puder alterar
  marcações ([`docs/operacao/papeis-do-banco.md`](docs/operacao/papeis-do-banco.md)).
- **NSR e hash encadeado:** cada marcação recebe um número sequencial sem lacuna por estabelecimento e um hash
  SHA-256 que encadeia com a anterior; adulterar ou apagar uma linha quebra a cadeia, e o auditor confere
  ([ADR-0002](docs/adr/0002-modelo-da-arp.md)).
- **Correção sem apagar:** marcação esquecida entra como **inclusão** separada, com justificativa obrigatória,
  identificada como "Incluída" e registrada na trilha; nada se exclui
  ([ADR-0008](docs/adr/0008-inclusao-de-marcacao-esquecida-pelo-funcionario.md), passo de teste desligado por padrão).
- **Trilha de auditoria imutável** e perfil **Auditor** somente leitura, que vê as marcações, a localização e a
  integridade da cadeia sem poder escrever nada.
- **Segurança verificável:** sessão única por usuário (o último login derruba o anterior), token de 12 horas,
  senha provisória com troca obrigatória, pedido "esqueci minha senha" atendido pelo RH (cancelado se a pessoa
  lembrar a senha e entrar), limite de tentativas de login, CSP sem `unsafe-inline` e sem CDN,
  cabeçalhos de segurança, TLS obrigatório até o banco, nenhum dado pessoal em log (um teste vigia).

## Perfis e funcionalidades

| Perfil | O que faz |
|--------|-----------|
| **Funcionário** | Bate o ponto (entrada, intervalo, saída) com local e GPS; vê o histórico, o banco de horas e o relatório do período; é avisado de **marcação incompleta** (entrada sem saída) e pode incluir a que esqueceu, com justificativa, quando a função está ligada |
| **RH** | Cadastra e edita funcionários (CPF, estabelecimento, cargo, perfil; contas RH só o administrador cria, promove, rebaixa ou redefine a senha); vê as **marcações incompletas da equipe**; se tiver funcionário vinculado, também bate o próprio ponto |
| **Administrador** | Tudo do RH, mais estabelecimentos (empregador), cargos (por tipo: Gerência, Liderança, Administrativo, Operacional), permissões e painel geral. O sistema nunca fica sem um administrador ativo |
| **Auditor** | Somente leitura: marcações, inclusões, localização (com registro de quem consultou), espelho mensal em PDF da pessoa escolhida e conferência da cadeia de hash |

Outras regras visíveis na tela: marcação depois das **23:30** é aceita e sinalizada; toda listagem é paginada;
quem perde a sessão (vencida ou derrubada por outro login) volta ao login com o motivo.

---

## Arquitetura

```
Navegador (HTML/CSS/JS, CSP fechada)
   │  HTTPS · token JWT (claim de sessão)
   ▼
Nginx (único serviço público: IP real do cliente, limites, cabeçalhos, esconde o /actuator)
   │  rede privada
   ▼
Spring Boot: controlador → serviço (regras) → repositório JPA
   │  TLS · papel registro_ponto_app (sem UPDATE/DELETE nas marcações)
   ▼
PostgreSQL 17 (schema só pelo Flyway, com o papel dono)
```

Pastas em `src/main/java/com/app/registro_ponto/`: `controlador/` (API HTTP), `servico/` (regras), `dominio/`
(regras puras: hash, CPF/CNPJ, análise de marcações), `repositorio/`, `modelo/` (entidades), `dto/`,
`seguranca/` (JWT, filtro, sessão), `config/` e `observabilidade/` (log estruturado e id de requisição).
Decisões em [`docs/adr/`](docs/adr/README.md); regras numeradas e critérios de aceite na
[spec do registro imutável](docs/specs/2026-11-rep-p-registro-imutavel.md).

---

## Como rodar localmente

Pré-requisitos: **JDK 21**, **Docker** (Docker Desktop no Windows) e um `.env` na raiz com `DB_PASSWORD`
(copie o [`.env.example`](.env.example); o `.env` não vai para o Git).

```bash
./mvnw spring-boot:run        # Windows: .\mvnw.cmd spring-boot:run
```

No perfil `dev` o PostgreSQL sobe sozinho pelo [`compose.yaml`](compose.yaml) (porta aleatória no localhost), e,
sem `JWT_SECRET` e `ADMIN_SENHA_INICIAL`, a aplicação gera uma chave efêmera e uma senha aleatória para o `admin`,
exibida **uma vez** no log. Abra [http://localhost:8080](http://localhost:8080).

Fora do perfil `dev` não há atalho: sem `JWT_SECRET`, `ADMIN_SENHA_INICIAL` (no primeiro uso),
`DB_URL`/`DB_USER`/`DB_PASSWORD` (papel restrito) e `DB_OWNER_USER`/`DB_OWNER_PASSWORD` (dono, só para o Flyway),
a aplicação não sobe. Publicação no Railway (staging e produção, domínio próprio, proxy, variáveis):
[`docs/deploy.md`](docs/deploy.md).

## Testes e qualidade

```bash
./mvnw -B clean verify        # lint + mais de 500 testes; os de integração sobem um PostgreSQL real (Testcontainers)
```

CI em todo push e PR ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)):

| Job | O que barra |
|-----|-------------|
| Build & Test | Checkstyle, Spotless (google-java-format AOSP nos arquivos alterados) e `./mvnw -B clean verify` |
| Imagens (Docker, Trivy e fumaça) | Constrói a imagem da aplicação e a do proxy, reprova CVE HIGH/CRITICAL com correção e roda os testes de fumaça com os contêineres reais ([`deploy/`](deploy)) |
| SAST (Semgrep) | Regras `p/java` e `p/owasp-top-ten` |
| Secrets (Gitleaks) | Segredo no histórico inteiro |

- A `main` exige PR e os checks `Build & Test`, `SAST (Semgrep)` e `Secrets (Gitleaks)`, inclusive para
  administradores; sem push direto, force push ou deleção.
- Auditoria semanal de dependências (OWASP Dependency-Check) e Dependabot para Maven e Actions.
- SBOM (CycloneDX) das duas imagens em todo PR e anexado a cada release da `main`, com tag por data (`vAAAA.MM.DD`).
- Hook local (uma vez por clone): `git config core.hooksPath .githooks` (Gitleaks e `./mvnw validate`).
  Antes de commitar: `./mvnw spotless:apply`.
- Testes de comportamento cobrem autorização por perfil, imutabilidade no banco, concorrência, N+1 nas listagens,
  cabeçalhos de segurança e a sessão única. Cada regra de segurança nova é conferida também por **mutação manual**:
  a proteção é retirada de propósito e o teste precisa falhar.

## Documentação

| Assunto | Onde |
|---------|------|
| Decisões de arquitetura (ADRs) | [`docs/adr/`](docs/adr/README.md) |
| Regras, critérios de aceite e tarefas | [`docs/specs/`](docs/specs) |
| Deploy, staging e produção | [`docs/deploy.md`](docs/deploy.md) |
| Papéis do banco e imutabilidade | [`docs/operacao/papeis-do-banco.md`](docs/operacao/papeis-do-banco.md) |
| Logs, id de requisição e saúde | [`docs/operacao/logs.md`](docs/operacao/logs.md) |
| Como contribuir | [`CONTRIBUTING.md`](CONTRIBUTING.md) |

## Fluxo de trabalho

`feat/`, `fix/`, `chore/` ou `docs/` → **`develop`** (staging) → **`release/AAAA.MM.DD`** → **`main`** (produção, só por release).
Um PR por entrega, com base na `develop` atualizada, Conventional Commits e **merge commit** (nunca squash,
[ADR-0005](docs/adr/0005-fluxo-de-trabalho-com-issues.md)). Toda mudança passa pelo staging antes da release.
O PR de release sai da branch `release/…`, não da `develop`, para o GitHub poder apagar a branch mergeada sem remover a `develop`.

## Próximos passos

O backlog está nas issues: epic geral [#43](https://github.com/Krsoliveira/Registros_Ponto/issues/43) e de
frontend [#97](https://github.com/Krsoliveira/Registros_Ponto/issues/97). Antes da produção:

- Decisão jurídica sobre o ajuste de marcações pelo funcionário (aprovação, limites) —
  [#130](https://github.com/Krsoliveira/Registros_Ponto/issues/130).
- Geolocalização e LGPD: consentimento, relatório de impacto, guarda da coordenada e transparência ao titular —
  #78, #80, #81, #108.
- Comprovante e arquivos fiscais assinados (AFD, AEJ), Hora Legal e backup testado — itens do REP-P na spec.
- Release `release/AAAA.MM.DD` → `main` e o ambiente de produção.

## Licença

Projeto disponibilizado sob a [licença MIT](LICENSE). Componentes de terceiros mantêm suas respectivas licenças.
