# Guia de deploy (Railway)

Roteiro de operação para publicar o Registro de Ponto no Railway, com domínio próprio, em dois ambientes
(**staging** e **produção**). Decisão e plano: issue #95; imagens: `Dockerfile` (aplicação) e
[`deploy/proxy/`](../deploy/proxy/README.md) (proxy). Papéis do banco: [`operacao/papeis-do-banco.md`](operacao/papeis-do-banco.md).
Logs e saúde: [`operacao/logs.md`](operacao/logs.md).

> **Estado:** executado no **staging** (22/11/2026) e na **produção** (28/11/2026, release `v2026.11.28`). Cada passo
> que depende do painel do Railway ou do Registro.br diz **"Conferir"** o que deve aparecer; o que a realidade mostrou
> diferente do previsto está corrigido aqui (seção 8 e seção 11).
>
> **Situação atual (15/12/2026):** o **staging está no ar** (religado em 15/12/2026; em 16/12 o banco chegou à V19 pelo deploy automático); a **produção continua desligada**. Ver a seção 13.

## 1. Visão geral

```
Internet ──► borda do Railway (TLS) ──► [proxy Nginx]  ──► [app Spring Boot] ──► [PostgreSQL 17]
              domínio público            único serviço      rede privada          rede privada
                                         com domínio        (sem domínio)         (sem acesso externo)
```

| Ambiente | Branch que publica | Domínio | Dados |
|---|---|---|---|
| `staging` | `develop` | `ponto-teste.krsoliveira.com.br` | Só fictícios; e-mail e integrações desligados |
| `production` | `main` (só recebe release da `develop`) | `ponto.krsoliveira.com.br` | Reais **somente** depois da #78 (consentimento) e da #80 (RIPD) |

Toda mudança passa pelo staging antes da produção (ADR-0005, adendo de 22/11). Os domínios
`contas.krsoliveira.com.br` e `teste.krsoliveira.com.br` são do app de finanças e **não** se usam aqui.

## 2. Serviços por ambiente

Os nomes importam: as variáveis por referência (`${{Postgres.…}}`) e o DNS privado dependem deles.

| Serviço | Origem | Build | Rede | Recursos (ponto de partida) | Healthcheck |
|---|---|---|---|---|---|
| `Postgres` | imagem `ghcr.io/railwayapp-templates/postgres-ssl:17` (**17**, alinhado a testes, Compose e ADR-0003; o template novo nasce no 18 e o volume não volta de versão) | — | só privada | padrão do template | — |
| `app` | repositório `Krsoliveira/Registros_Ponto`, branch do ambiente | Dockerfile da raiz (**trocar o builder de Railpack para Dockerfile**) | só privada | 1 vCPU / 1 GB | `/actuator/health/readiness` |
| `proxy` | mesmo repositório e branch | Root Directory `/deploy/proxy`, builder Dockerfile | **domínio público** | 0,5 vCPU / 0,25 GB | `/healthz` |

Watch Paths (só reconstruir o que mudou; os padrões partem sempre de `/`, mesmo com Root Directory): `app` → `/src/**`, `/pom.xml`, `/Dockerfile`; `proxy` → `/deploy/proxy/**`.
O healthcheck se configura em **Deploy → Healthcheck Path**: o Railway só remove o deploy anterior depois que o novo responde. Com Watch Paths, um commit vazio não dispara deploy (use *Deploy Latest Commit*).
Ligue **Wait for CI** nos dois: só publica commit com os workflows do GitHub Actions verdes.

> **Limites de recurso:** o Railway cria réplicas no máximo do plano (no Pro, 24 vCPU / 24 GB). Defina os limites
> acima **antes** do primeiro deploy: com `MaxRAMPercentage=75` a JVM cresceria até ~18 GB, cobrados.

## 3. Variáveis

Nunca no repositório. Valores sensíveis como **variáveis protegidas (sealed)**. Para conferir, liste **só os
nomes**: `railway variable list` imprime os valores. Segredos são **novos em cada ambiente**; nada é copiado da
produção para o staging.

### `app`

| Variável | Valor | Observação |
|---|---|---|
| `PORT` | `8080` | O proxy aponta para ela |
| `JWT_SECRET` | `openssl rand -base64 48` | Novo por ambiente. Trocar invalida todos os tokens |
| `ADMIN_SENHA_INICIAL` | senha forte gerada | Só vale na **criação** do usuário `admin`; trocar depois não muda a senha (a troca é pela tela). A conta nasce com troca obrigatória |
| `DB_URL` | `jdbc:postgresql://${{Postgres.RAILWAY_PRIVATE_DOMAIN}}:5432/${{Postgres.PGDATABASE}}?connectTimeout=5&socketTimeout=30&sslmode=require` | Prazos explícitos (regra do projeto) e TLS obrigatório (seção "TLS da conexão com o banco") |
| `DB_USER` | `registro_ponto_app` | Papel **restrito** (seção 5) |
| `DB_PASSWORD` | senha do papel restrito (gerada) | sealed |
| `DB_OWNER_USER` | `${{Postgres.PGUSER}}` | Só o Flyway |
| `DB_OWNER_PASSWORD` | `${{Postgres.PGPASSWORD}}` | |
| `CORS_ORIGENS` | vazio (padrão) **ou** o domínio público do ambiente | Vazio = sem CORS (o front é servido pela própria aplicação). Se definida, **precisa incluir o domínio público**, senão o POST do front leva 403 |
| `TRATAMENTO_INCLUSAO_PELO_FUNCIONARIO` | `false` ou **não definir** (desligada) | **Só no staging**: `true` deixa o funcionário incluir marcação esquecida, com justificativa e sem aprovação (ADR-0008, passo de teste). Em produção fica `false` até o jurídico decidir (P9). **Nunca texto vazio**: a aplicação não sobe (`Invalid boolean value []`) |
| `TRATAMENTO_DESCONSIDERACAO_PELO_RH` | **não definir** (desligada) | **Só no staging**: `true` deixa o RH com `TRATAR_MARCACAO` desconsiderar marcações de outra pessoa (ADR-0010, `POST /api/ponto/tratamentos`). Não há desfazer e, até a inclusão pelo RH e a exibição (#165), a marcação desconsiderada some do resumo sem como substituí-la por ali. Em produção fica desligada até o jurídico decidir (P1 da spec de tratamento). **Nunca texto vazio** |

**Não definir:** `SPRING_PROFILES_ACTIVE` (o `dev` ligaria segredos efêmeros e Docker Compose),
`APP_BANCO_EXIGIR_PAPEL_RESTRITO=false` (a aplicação deve **recusar subir** se o papel do banco puder alterar marcações).
Conferir os nomes das variáveis do template do Postgres (`PGHOST`, `PGUSER`, `PGPASSWORD`, `PGDATABASE`,
`RAILWAY_PRIVATE_DOMAIN`) no painel do serviço antes de referenciá-las.

### `proxy`

| Variável | Valor | Observação |
|---|---|---|
| `APP_ENDERECO` | `${{app.RAILWAY_PRIVATE_DOMAIN}}:8080` | Obrigatória: sem ela o proxy **recusa subir** |
| `BORDA_CONFIAVEL` | começa **sem definir** (padrão `127.0.0.1/32`: não confia em ninguém) | Definir só depois de medir a faixa real (seção 7) |
| `PORT` | `8080` | A porta de destino do domínio público também é `8080` |

## 4. Pré-requisitos

- Conta Railway Pro e o app do Railway no GitHub com acesso ao repositório (aceitar as permissões novas, senão o Wait for CI não enxerga os workflows).
- #114 e #118 mescladas na `develop` (Dockerfile da aplicação e do proxy). Para a produção, a release `develop` → `main` feita (a `main` precisa ter os dois Dockerfiles).
- Acesso à zona DNS de `krsoliveira.com.br` no Registro.br.
- `openssl` local para gerar os segredos. Gere, cole direto no painel e **não** guarde em arquivo, conversa ou commit.

## 5. Staging, passo a passo

Cada passo é uma operação no Railway; peça aprovação (ou execute você) antes de cada uma. Depois de cada passo,
confira com `describe-environment` (MCP) ou o painel.

1. **Projeto novo** `registro-ponto` na conta Pro. Ele nasce com o ambiente `production` vazio: deixe-o assim
   até a release. Crie o ambiente `staging` e faça o resto nele.
2. **Postgres 17:** serviço `Postgres` com a imagem `postgres-ssl:17` e um volume. **Sem** TCP proxy público.
   *Conferir:* o serviço sobe e o volume está montado em `/var/lib/postgresql/data`.
3. **Papel da aplicação, antes da primeira subida da `app`** (a V7 só concede permissões se o papel já existir).
   Gere a senha (`openssl rand -hex 24`) e rode como dono, **pela aba Data do Postgres** (sem abrir o banco à internet):

   ```sql
   CREATE ROLE registro_ponto_app LOGIN PASSWORD '<senha-gerada>' NOSUPERUSER NOCREATEDB NOCREATEROLE;
   ```

   Guarde a senha só em `DB_PASSWORD` (sealed). Se a aba Data não aceitar o comando, use um proxy TCP
   **temporário** e apague-o em seguida, com aprovação. Se o papel for criado depois da V7 ter rodado, aplique o
   bloco da V7 à mão (`operacao/papeis-do-banco.md`).
4. **Serviço `app`:** repositório, branch `develop`, builder **Dockerfile**, Watch Paths, variáveis da seção 3,
   limites, healthcheck, **sem domínio público**, Wait for CI.
   *Conferir (logs, JSON):* `Successfully applied … migrations`, `Started RegistroPontoApplication`, e **nenhum**
   aviso de papel de banco (`PapelDoBancoGuarda`). Se a guarda recusar, o papel tem privilégio demais.
5. **Serviço `proxy`:** Root Directory `/deploy/proxy`, builder Dockerfile, variáveis, limites, healthcheck
   `/healthz`, Wait for CI.
6. **Domínio público** do `proxy`: adicionar `ponto-teste.krsoliveira.com.br` (porta de destino `8080`).
   Só **depois** que o domínio aparecer listado no serviço, crie no Registro.br o **CNAME** para o alvo mostrado e o
   **TXT** `_railway-verify` pedido. Alvo e valor mudam se o pedido não foi aplicado: copie na hora. Mudanças no
   painel ficam *staged* até **Deploy**; sem aplicar, o domínio some.
   *Conferir:* certificado emitido (cadeado) e `https://ponto-teste.krsoliveira.com.br/healthz` responde `ok`.
7. **Fumaça no staging** (seção 6).
8. **Medir `BORDA_CONFIAVEL`** e redeploy do proxy (seção 7).

## 6. Fumaça no ambiente

Com dados fictícios, pelo domínio público:

- [ ] `GET /healthz` → 200; `GET /actuator/health/readiness` → **404** (a saúde é da plataforma).
- [ ] `curl -sI` na página: `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy` e `Strict-Transport-Security` (6 meses) **uma vez cada**; sem versão do Nginx.
- [ ] Login do `admin` com `ADMIN_SENHA_INICIAL` → tela de troca de senha; troca; entra.
- [ ] Cadastro de estabelecimento e de funcionários; senha provisória mostrada uma vez.
- [ ] Marcar ponto (com e sem GPS); o admin **não** vê a coordenada; o auditor vê e a consulta aparece na trilha.
- [ ] Seis logins errados seguidos de uma conta → o 6º é **429** com `Retry-After`.
- [ ] Toda resposta da aplicação traz `X-Request-Id`; o mesmo id aparece no log do `proxy` e no da `app`. O `/healthz` é respondido pelo próprio Nginx e não traz o cabeçalho (teste numa rota da API, por exemplo `/api/funcionarios` → 401).
- [ ] Nos logs: nenhum CPF, senha, token ou coordenada.

## 7. Medir a faixa da borda (`BORDA_CONFIAVEL`)

O limite de login depende do IP do cliente. Com o padrão (`127.0.0.1/32`) o proxy não confia em ninguém e o campo
`ip` do log de acesso mostra o endereço de **quem conecta no proxy**, isto é, a borda da plataforma.

1. Faça algumas requisições pelo domínio e leia o campo `ip` no log do `proxy`. Em outro projeto foi medido
   `100.64.0.0/10` (IPv4) e `fd..` (IPv6), mas **meça aqui**: a faixa pode diferir.
2. Defina `BORDA_CONFIAVEL` com a faixa medida (um CIDR) e faça o deploy do `proxy`.
3. Confira: o `ip` do log passa a ser o **seu** IP de cliente; com um `X-Real-IP` forjado na requisição, o log
   continua mostrando o seu IP (a borda descarta o cabeçalho do cliente).
4. Prove o limite por cliente com **duas redes diferentes** (ex.: seu computador e o celular em 4G): o 6º login
   errado de cada um é bloqueado na própria 6ª tentativa. Um bloqueio contínuo com uma tentativa a cada 10 s
   não prova nada (a janela esvazia).
5. Faixa errada degrada para "todos dividem o limite", nunca para "dá para forjar". Se o limite bloquear
   usuários legítimos juntos, a faixa está errada.

A aplicação, por sua vez, só aceita o IP do proxy vindo da rede privada (`10.x` e `fc00::/7`, no `Dockerfile`).
A rede privada de ambiente novo é *dual stack*: se o proxy chegar à aplicação por um endereço fora dessa faixa,
o IP do cliente volta a ser o do proxy (limite compartilhado): ajuste a faixa no `Dockerfile` com teste.

## 8. Produção

Feita em 28/11/2026 (`ponto.krsoliveira.com.br`, release `v2026.11.28`), **só com dados fictícios** até a #78 e a #80.

1. **Release:** branch `release/AAAA.MM.DD` a partir da `develop`, PR dessa branch para a `main` com **merge commit** (nunca squash), com o staging validado.
   O GitHub apaga a branch de release depois do merge. Não abra o PR a partir da `develop`: isso apagaria a `develop`.
2. **Duplicar o staging:** `railway environment new production --duplicate staging`. **Pela CLI, a duplicação aplica
   na hora** (a documentação fala em mudanças *staged*): o Postgres sobe e `app`/`proxy` entram na fila com a branch
   e os segredos do staging. Cancele já os dois deploys, por id e só no ambiente novo:
   `railway api 'mutation { deploymentCancel(id: "<id>") }'` (o `railway down` não remove deploy em andamento).
   *Conferir:* o log do Postgres novo mostra "PostgreSQL init process complete" (volume vazio); a configuração
   (builder, Watch Paths, limites, healthcheck, Wait for CI) vem copiada; o domínio do staging **não** vem.
3. **Branch `main`** em `app` e `proxy`, como mudança *staged* com o `environmentId` da produção
   (`connect-service-source` com `staged: true`); sem isso a troca vale para **todos** os ambientes.
4. **Segredos novos, pelo painel**, como mudança *staged*: `JWT_SECRET` (`openssl rand -base64 48`),
   `ADMIN_SENHA_INICIAL`, `DB_PASSWORD` e a senha do Postgres (`POSTGRES_PASSWORD` e `PGPASSWORD`, depois de
   `ALTER USER postgres WITH PASSWORD '…'` na aba Data). Variáveis **seladas não se leem de volta** (a CLI devolve
   `null`): não compare valores entre ambientes; prove por comportamento (passo 8). Com mudanças *staged* no
   ambiente, o `railway variable set --skip-deploys` da CLI responde "Set" mas não entra no patch: use o painel.
5. **Papel do banco** (passo 3 da seção 5) na aba Data **da produção**, com a senha copiada do `DB_PASSWORD`. Se o
   papel nascer depois das migrações, aplique o bloco completo de `operacao/papeis-do-banco.md`.
6. **Aplicar** (Deploy das mudanças *staged*) e conferir no log da `app`: `Successfully applied 15 migrations`,
   `Started RegistroPontoApplication`, `Usuário 'admin' criado` e **nenhum** aviso da guarda do papel.
   `password authentication failed for user "registro_ponto_app"` = papel ausente ou senha diferente do `DB_PASSWORD`.
7. **Domínio:** `railway domain ponto.krsoliveira.com.br -s proxy -e production -p 8080` devolve o CNAME e o TXT.
   No Registro.br, crie os dois e clique em **Salvar alterações**; a zona publica em alguns minutos. Confira nos
   servidores autoritativos (`nslookup -type=CNAME ponto.krsoliveira.com.br b.sec.dns.br`) antes de esperar o
   Railway. Consultar o TXT antes de ele existir deixa um cache negativo nos resolvedores por alguns minutos.
8. **Fumaça** (seção 6) e **`BORDA_CONFIAVEL`** (seção 7): na produção, a borda chegou por `100.64.0.x`, a mesma
   faixa do staging (`100.64.0.0/10`). Sem ela, o 6º login errado **não** é bloqueado (cada requisição chega por um
   nó diferente da borda e cai num contador novo). Um token do staging recusado na produção **não** prova que o
   `JWT_SECRET` é próprio: a sessão única recusaria de qualquer forma (seção 10, "Achado aceito no Gitleaks").
9. **Dados reais só depois** da #78 e da #80. Até lá, produção com dados fictícios.

## 9. Release e rollback

**Release** (cada ambiente publica sozinho ao receber commit na sua branch, com Wait for CI):

1. `pg_dump -Fc` do banco **antes** de uma release com migração, e conferir a restauração em um banco à parte
   (roteiro e exemplo medido em [`ensaios/2026-11-rollback-da-v4.md`](ensaios/2026-11-rollback-da-v4.md)).
2. Merge na `develop` → staging publica → fumaça → branch `release/AAAA.MM.DD` → PR para a `main`.
3. Acompanhar o deploy: Flyway aplicou? readiness verde? Erros 5xx no log?

**Antes de voltar para uma versão anterior à V20** (permissão `TRATAR_MARCACAO`, ADR-0010), rode no banco:
`UPDATE permissoes_perfil SET permitido = false WHERE recurso = 'TRATAR_MARCACAO';`. Sem isso a versão antiga
responde 500 em `/api/permissoes/minhas` para o RH.

**V22** (padrão de jornada em ciclo, ADR-0013): só acrescenta colunas opcionais, e a versão anterior sobe contra
ela (ensaiado em 19/12/2026). Voltar o código basta, mas quem tiver padrão volta a ser calculado por carga ÷ 5.

**Antes de voltar para uma versão anterior à V21** (carga semanal decimal, ADR-0011): a versão antiga não sobe
contra as colunas `NUMERIC` (`ddl-auto=validate`), mesmo sem nenhuma carga decimal. Faça `pg_dump -Fc` antes de
publicar a V21; no staging, que publica sozinho, isso é **antes do merge** na `develop`. Para voltar, com a
aplicação parada:

1. Confira se existe carga decimal:
   `SELECT count(*) FROM funcionarios WHERE carga_horaria_semanal <> trunc(carga_horaria_semanal);` e o mesmo
   em `jornada_funcionario`.
2. **Zero nas duas:** com o usuário dono do banco, numa transação:
   ```sql
   BEGIN;
   ALTER TABLE funcionarios ALTER COLUMN carga_horaria_semanal TYPE INTEGER;
   ALTER TABLE jornada_funcionario ALTER COLUMN carga_horaria_semanal TYPE INTEGER;
   DELETE FROM flyway_schema_history WHERE version = '21';
   COMMIT;
   ```
   Depois publique a versão anterior.
3. **Há carga decimal:** não converta (o banco arredondaria a carga). Prefira corrigir para a frente; voltar
   exige restaurar o dump, perdendo o que foi gravado depois dele.

**Rollback da aplicação:** no painel, menu "…" do deploy anterior bem-sucedido → *Rollback* (confirmar).
Funciona sem tocar no banco quando a migração nova é **compatível com a versão anterior** (colunas novas
opcionais). O Flyway não tem "desfazer": migração aplicada nunca é editada; correção é uma migração nova
(*forward-fix*). Se a versão anterior não for compatível, restaurar o dump (aplicação parada, banco recriado,
`pg_restore --exit-on-error`), o que apaga o que foi gravado depois do dump.

**Proxy:** reverter o commit de `deploy/proxy/` ou reimplantar a versão anterior; não há estado.

## 10. Operação

- **Logs:** JSON em stdout; filtre por `requestId` e por `evento` (`LOGIN_BLOQUEADO`, `ACESSO_NEGADO`). Ver `operacao/logs.md`.
- **Troca de `JWT_SECRET`:** derruba todas as sessões; planeje fora do horário de uso.
- **Imagens base e Trivy:** troca de JRE ou de Nginx = tag e digest juntos, build sem cache e Trivy verde
  (a base do Nginx prende a versão do pacote; ver o `Dockerfile` do proxy). O Dependabot ainda não cobre Docker (#116).
- **Custo:** três serviços por ambiente; conferir uso e limites após a primeira semana. Desligados (seção 13), resta só o armazenamento dos volumes.
- **Segredo vazado:** trocar na hora (variável nova, redeploy) e revisar o log; o Gitleaks do CI roda no histórico.
- **Achado aceito no Gitleaks** (`.gitleaks-baseline.json`, #159): o `jwt.secret` escrito direto em
  `application.properties` no commit `f544b28` (11/04/2026). Está aceito porque o valor foi aposentado: nunca
  reutilizar, e os dois ambientes receberam chave nova em 20/12/2026. O histórico não é reescrito (repositório privado;
  antes de torná-lo público, reavaliar). Só a chave também não basta para forjar uma sessão: o token precisa do `sid`
  igual à sessão atual do usuário, guardada no banco. Qualquer achado fora do baseline continua barrando o CI.

## 11. Armadilhas conhecidas

- O builder nasce em **Railpack**: sem trocar para **Dockerfile**, o build falha ("could not determine how to build").
- *Config as code* (`railway.json`/`.toml`) está obsoleto para serviços novos: configure no painel e mantenha este guia.
- **Mudanças ficam *staged*** até o Deploy; um push antes disso publica com a configuração antiga.
- Variáveis `${{serviço.VAR}}` usam o **nome do serviço**; renomear não muda o DNS privado (`xxx.railway.internal`), que se edita em Networking.
- Security updates do Dependabot rodam como Actions e **contam** no Wait for CI: um alerta sem correção faz o deploy ficar *SKIPPED*.
- O volume do Postgres não volta de versão: não trocar 17 por 18 com dados.
- Duplicar ambiente pela CLI aplica na hora, com a branch e os segredos da origem (seção 8, passo 2).
- Variável selada lê `null`: comparar ambientes por valor dá falso "igual".
- Booleano como texto vazio derruba a subida da `app`: desligado é `false` ou ausente.
- A API do Railway não apaga variável sem disparar deploy: antes do primeiro deploy, troque por um valor seguro.

## 12. Limites e pendências conhecidas

| Item | Onde |
|---|---|
| Alertas e métricas (taxa de 5xx, `LOGIN_BLOQUEADO`, readiness) | #115 |
| Dependabot para Docker; Trivy e `curl` do teste sem atualização automática | #116 |
| CSP restrita (depende de servir fontes e ícones do próprio domínio) | #102, #111 |
| E-mail (Resend: ativação e recuperação de senha); no staging fica desligado | #96 |
| Consentimento e RIPD antes de dado pessoal real | #78, #80 |
| Backup agendado e ensaio de restauração em produção | #38 (T9) |
| Confirmar a identidade do servidor do banco (`verify-ca` ou `verify-full`, exige levar a CA do Railway ao contêiner e acompanhar a rotação) — hoje só se exige TLS | #119 |

## 13. Desligar e religar os ambientes

O Railway não tem "desabilitar" para serviço; o equivalente é **remover o deploy ativo**. Em 02/12/2026, `app`, `proxy`
e `Postgres` de **staging** e **produção** foram desligados assim:

```bash
railway down -s proxy -e <ambiente> -y   # depois app, depois Postgres
```

- **Preservado:** serviços, variáveis, domínios e **volumes do Postgres (dados)**. O volume continua cobrando armazenamento.
- **Efeito:** os domínios passam a responder 404 da borda do Railway; o último deploy fica `REMOVED`.
- **Deploy automático:** não existe chave para desligá-lo. Cada serviço publica ao receber commit na sua branch
  (`develop` no staging, `main` na produção), com Wait for CI, mas só quando o commit toca os caminhos observados
  (*Watch Paths*): `app` em `/src/**`, `/pom.xml` e `/Dockerfile`; `proxy` em `/deploy/proxy/**`. O Postgres é imagem,
  sem repositório, e nunca dispara. Consequências:
  - mudança só de `docs/`, `README.md` ou workflows **não** liga nada (o deploy nasce `SKIPPED`);
  - mudança em `src/`, `pom.xml` ou `Dockerfile` (inclusive PR do Dependabot) tenta subir o `app`; sem o Postgres ele
    falha no healthcheck. Remova o deploy com `railway down -s app -e <ambiente> -y`;
  - mudança em `deploy/proxy/` sobe o `proxy`, que responde, mas sem `app` por trás.
  Decisão (02/12/2026): **não alterar** Watch Paths nem desconectar o repositório (mexer em infraestrutura dos dois
  ambientes e depender de desfazer ao religar); basta remover o deploy que aparecer. Se mudar de ideia, registre aqui
  o que foi alterado e a reversão.
- **Antes de desligar com dados que importam**, faça o `pg_dump -Fc` (seção 9); o backup agendado ainda é a #38.

**Religar:** pelo painel, *Redeploy* nesta ordem: **Postgres**, aguardar saudável, **`app`** (conferir `Successfully applied
N migrations` e `Started RegistroPontoApplication`) e **`proxy`**. Depois rode a fumaça (seção 6). Se o deploy automático
foi desligado, ligue de novo.

**Registro: staging religado em 15/12/2026.**

- **Antes:** backup do volume do Postgres pelo Railway (`antes-de-religar-V15`, 879 MB, sem expiração), com o banco na V15.
- **Postgres:** *Redeploy* do último deploy removido; ficou online em cerca de 20 s.
- **`app`:** o merge do PR #170 já havia criado o deploy, parado em *Waiting for CI*; liberado o CI, ele subiu sozinho no commit do
  merge. O Flyway aplicou a V16 e a V17 (`Successfully applied 2 migrations`, versão v17).
- **`proxy`:** todos os deploys antigos estavam `SKIPPED` ou `REMOVED`, então o *Redeploy* simples não serve; foi preciso construir
  o último commit (`latestCommit`). Subiu em cerca de 20 s.
- **Fumaça sem login:** `/healthz` 200, `/actuator/health/readiness` 404, `/api/funcionarios` sem token 401 e cabeçalhos de
  segurança presentes. O login, o cadastro, a marcação e o limite de 429 (itens da seção 6 que pedem sessão) **não** foram
  conferidos nesse dia.
- **`JWT_SECRET` e `ADMIN_SENHA_INICIAL`:** são variáveis seladas (não se leem de volta). Não foram trocadas; a prova de que o
  segredo do staging difere do antigo segue pendente na #159. Resolvido em 20/12/2026, abaixo.
- **20/12/2026:** `JWT_SECRET` novo no staging (com redeploy) e na produção (`--skip-deploys`, segue desligada), gerado
  na máquina e enviado direto pela CLI. As duas variáveis continuam seladas.
- **Daqui para frente:** todo merge na `develop` que toque `src/`, `pom.xml` ou `Dockerfile` publica no staging. Para desligar de
  novo, `railway down` nos três serviços (a ordem inversa) e o volume e o backup ficam preservados.
- **Produção:** não foi tocada; continua desligada.

## TLS da conexão com o banco (#119)

**Decisão (2026-11-25):** `sslmode=require` no `DB_URL` da aplicação, e nada mais.

**O que foi medido no staging** (consulta só de leitura, `pg_stat_ssl`, `SHOW ssl` e `pg_hba_file_rules`):
- O servidor (imagem `postgres-ssl` do Railway) está com `ssl = on`, TLS mínimo 1.2 e certificado próprio.
- Todas as sessões da aplicação já estavam em **TLSv1.3, AES-256-GCM**: o `sslmode=prefer` (padrão do driver)
  já negociava TLS.
- O `pg_hba` do servidor é `host all all all scram-sha-256` (aceita com ou sem SSL), e vem da imagem; não se muda.

**Por que `require`:** com `prefer`, se o servidor deixasse de oferecer TLS (troca de imagem, configuração) ou algo
na rede forçasse a recusa, a aplicação cairia para texto puro **sem avisar**. Com `require` ela **não conecta**
(falha fechada), em vez de seguir sem criptografia. Não exige certificado nem CA no contêiner.

**Limitação aceita:** `require` não confirma a identidade do servidor (não há verificação de certificado). Isso só
importaria diante de um atacante dentro da rede privada do próprio projeto no Railway. Confirmar a identidade
(`verify-ca`/`verify-full`) pede levar a CA do Railway ao contêiner e acompanhar a rotação do certificado, o que é
frágil e desproporcional ao risco hoje; fica registrado na tabela de pendências acima.

**Prova:** no staging a variável foi trocada e o serviço reiniciou, aplicou a checagem do Flyway e passou a atender
(login e demais rotas respondem), o que só acontece com TLS, porque `require` falha sem ele. Em produção, definir o
mesmo `DB_URL` desde o primeiro deploy.

**Só no Railway:** `sslmode=require` fica na variável do ambiente, nunca no `application.properties`: o PostgreSQL
local (Docker Compose e testes) não tem SSL.

**Rollback:** voltar o `DB_URL` ao valor sem `sslmode` (a aplicação reinicia sozinha).
