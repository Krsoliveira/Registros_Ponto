# ADR-0003: Banco PostgreSQL 17 com Flyway; fim do SQL Server e do H2

- **Status**: Aceita (decidida por Kaique em 2026-11-20; implementada no PR #62, issue #16)
- **Data**: 2026-11-20

## Contexto
O schema nascia de `ddl-auto=update`, sem histórico nem rollback, e o banco de desenvolvimento (H2 em modo SQL Server) era diferente do de produção (SQL Server). O núcleo do REP-P (NSR, hash, gatilhos de imutabilidade, papéis de banco; ver ADR-0002) só existe de verdade em um banco real. O usuário decidiu usar PostgreSQL nesta atualização.

## Decisão
1. **PostgreSQL 17** como único banco da aplicação.
2. **Flyway** como única origem do schema (`src/main/resources/db/migration`). `V1__schema_inicial.sql` foi gerada do mapeamento JPA contra um banco vazio e revisada à mão; `ddl-auto=validate` em todos os perfis (o Hibernate só confere). **Migração aplicada nunca é editada**: mudança nova entra em `V2`, `V3`...
3. **Dev** sobe o banco pelo `compose.yaml`, numa **porta aleatória no localhost**, com a senha vinda de `.env` (ignorado pelo Git). O Compose fica desligado fora do perfil `dev`.
4. Conexão por `DB_URL`, `DB_USER`, `DB_PASSWORD` e prazos explícitos (conexão 5 s, consulta 10 s, pool 10).
5. Saem o driver e o perfil do SQL Server, a DLL de autenticação do Windows e o H2. Os bancos locais antigos **não são migrados** (eram dados de desenvolvimento).

## Alternativas descartadas
| Alternativa | Por que não |
|---|---|
| Manter SQL Server | O usuário escolheu PostgreSQL; migrações teriam de existir nos dois dialetos |
| Manter o H2 em dev | Gatilhos, papéis e NSR não existiriam nele: dev e produção divergiriam justo no que tem valor legal |
| Liquibase | Mais cerimônia (XML/YAML) sem ganho aqui; SQL puro com Flyway é mais legível e revisável |
| `ddl-auto=update` | Sem histórico, sem rollback, e altera o banco sozinho |
| Porta fixa 5432 no Compose | Colide com PostgreSQL nativo ou outro contêiner na máquina de quem desenvolve (já aconteceu) |

## Consequências
- **Positivas**: schema versionado e revisável; dev igual a produção; teste que prova que as migrações aplicam e não foram editadas (`SchemaFlywayTest`).
- **Custos**: dev passa a exigir Docker e um `.env` com `DB_PASSWORD`; quem usava SQL Server perde o suporte (fica no histórico do Git).
- **Versão fixa na 17**: a imagem oficial do PostgreSQL 18 grava os dados em outro caminho de volume. Alinhar a versão antes de haver dado real em produção.
- **Riscos**: o `V1` divergir do mapeamento (coberto por `validate` e pelo teste); migração destrutiva exige backup e plano próprios (ver spec do registro imutável).
