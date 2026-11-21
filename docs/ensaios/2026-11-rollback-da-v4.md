# Ensaio de rollback da V4 (migração dos legados)

- **Data**: 2026-11-21
- **Escopo**: T4b da spec do registro imutável (CA-13: "o rollback restaura o estado anterior")
- **Resultado**: **passou**. O estado restaurado do dump ficou idêntico ao de antes da V4, e a V4 pôde ser aplicada de novo.

## O que foi feito

Contêiner descartável `postgres:17-alpine` (porta só em 127.0.0.1) e o jar da aplicação, com dados **sintéticos** (nenhum dado real).

1. Subir o jar com `SPRING_FLYWAY_TARGET=3`: schema até a V3.
2. Inserir 2 estabelecimentos, 3 funcionários (um sem CPF) e 1.200 marcações legadas.
3. Fotografar o estado: contagem e `md5` das colunas de dados de `registros_ponto`, `funcionarios` e `estabelecimentos`, mais as versões do Flyway.
4. `pg_dump -Fc` (formato custom) do banco.
5. Subir o jar com `SPRING_FLYWAY_TARGET=4`: a V4 migrou as 1.200 marcações (800 no estabelecimento A, 400 no B), nenhuma ficou sem NSR.
6. **Rollback**: `DROP DATABASE ... WITH (FORCE)`, `CREATE DATABASE` e `pg_restore --exit-on-error` do dump, sem erros.
7. Fotografar de novo e comparar com `diff`: contagens, `md5` e versões (`1,2,3`) iguais; 1.200 marcações com `nsr` nulo, como antes.
8. Subir o jar de novo com alvo 4 sobre o banco restaurado: a V4 reaplicou (1.200 migradas, 0 sem NSR).

## Como repetir em produção

1. Parar a aplicação (nenhuma marcação nova durante a janela).
2. `pg_dump -Fc` e **conferir a restauração em um banco à parte** antes de seguir.
3. Subir a versão com a V4. Se recusar (marcação de funcionário sem estabelecimento ou cadeia já iniciada), nada foi alterado: corrigir o cadastro e subir de novo.
4. Se for preciso voltar: parar a aplicação, recriar o banco, `pg_restore --exit-on-error`, e subir a versão anterior da aplicação (que ignora as colunas novas).

## Limites do ensaio

- Volume pequeno (1.200 marcações). O tempo da V4 em produção deve ser medido num banco de homologação com volume parecido.
- A restauração apaga o que foi gravado depois do dump; por isso a aplicação fica parada durante a janela.
- A V5 (T4c) só entra depois de repetir os passos 1 e 2 acima no ambiente de destino.
