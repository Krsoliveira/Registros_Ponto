# Spec: Primeiro dia de trabalho e jornada restante

- **Status**: Implementada
- **Data**: 2026-12-01
- **ADRs relacionados**: complementa [`2026-11-jornada-esperada.md`](2026-11-jornada-esperada.md)
- **Risco**: Médio (migração + impacto em banco de horas, resumo e painel)

## Problema

O esperado de trabalho conta dias úteis (seg–sex) no período **sem** saber quando o colaborador começou. Quem entra na quarta ou na sexta pode aparecer devendo a **carga semanal inteira** (ex. 44 h) naquela semana, em vez da **jornada restante** proporcional aos dias que ainda trabalha.

## Quem usa e o que pode fazer

| Perfil / permissão | Pode |
|---|---|
| RH / Admin (`FUNCIONARIO_CRUD`) | Informar e alterar o **primeiro dia de trabalho** no cadastro (nunca data futura, no cadastro novo e na edição; omitido no cadastro novo, vale hoje) |
| Funcionário / demais | Consultam banco e resumo com o esperado já proporcional |

## Regras de negócio

- **RN-01** Campo `primeiroDiaDeTrabalho` (date) no funcionário; obrigatório; no cadastro, padrão = hoje se omitido.
- **RN-02** Dia útil **anterior** a `primeiroDiaDeTrabalho` → **0 h** esperadas.
- **RN-03** Na semana de admissão, o teto de esperado é `carga_semanal × (N/5)` com `N` = dias úteis de `primeiroDia` até a sexta da mesma semana (feriados fora de `N`).
- **RN-04** Semanas seguintes: mesma regra de [`2026-11-jornada-esperada.md`](2026-11-jornada-esperada.md) (soma dia a dia `carga/5` em dias úteis).
- **RN-05** Alteração de `primeiroDiaDeTrabalho` na edição: data **não pode ser futura**; data no passado permitida (correção pelo RH).
- **RN-06** Migração: quem já existe recebe o **menor** entre `data_cadastro` e a data da primeira marcação (sem nenhuma das duas, `1900-01-01`), para nenhum dia com marcação sair do esperado e nenhum saldo histórico mudar.
- **RN-07** Banco de horas, resumo e painel usam o mesmo esperado, com o primeiro dia aplicado em um só lugar (`JornadaServico.diasDeTrabalho`).

## Critérios de aceite

- **CA-01** (RN-03) Dado carga 44 h e primeiro dia na quarta da semana, quando o esperado da semana (seg–dom) é calculado, então o valor é **26,4 h**, não 44 h.
- **CA-02** (RN-03) Dado carga 44 h e primeiro dia na sexta, quando calculado o esperado da semana, então **8,8 h**.
- **CA-03** (RN-02) Dado primeiro dia na quarta, quando o período inclui segunda e terça, então esperado nesses dias é **0**.
- **CA-04** (RN-05) Dado edição com primeiro dia futuro, quando grava, então **400** e nada muda.
- **CA-05** (RN-01) Dado cadastro sem data, quando grava, então `primeiroDiaDeTrabalho` = hoje.
- **CA-06** (RN-06) Dado funcionário existente com marcação anterior ao cadastro, quando a V16 roda, então o primeiro dia é a data da marcação; sem marcação, a do cadastro; sem nenhuma, `1900-01-01`.
- **CA-07** (RN-07) Dado primeiro dia no meio do período, quando se pede o resumo, então as horas extras usam o esperado só a partir dele.

## Contrato e dados

- API: `primeiroDiaDeTrabalho` em `FuncionarioDTO`, `FuncionarioAtualizacaoDTO`, `FuncionarioResumoDTO` (campo novo, ISO date).
- Migração: `V16__primeiro_dia_de_trabalho.sql`.
- O que **não** muda: sequência de marcações, vigência de carga, feriados.

## Fora de escopo

- Data de rescisão / fim de contrato.
- Jornada 12×36 (#149).
- Agendar primeiro dia no futuro na edição.

## Perguntas em aberto

| # | Pergunta | Dono | Resposta (data) |
|---|---|---|---|
| P1 | Alterar primeiro dia no passado recalcula saldo? | RH | Sim. **Sem trilha nesta versão**: a alteração não gera evento; dívida em #167 |

## Tarefas

| # | Tarefa | Critérios | Status | PR |
|---|---|---|---|---|
| T1 | Migração + entidade + API cadastro | CA-04, CA-05 | Feito | issue #161 |
| T2 | Cálculo em `JornadaServico` + testes | CA-01–CA-03 | Feito | issue #161 |
| T3 | UI funcionário | CA-05 | Feito | issue #161 |

## Rastreabilidade

| Critério | Teste |
|---|---|
| CA-01, CA-02, CA-03 | `JornadaServicoPrimeiroDiaTest` (`admissaoNaQuarta`, `admissaoNaSexta`, `diasAnterioresZerados`) |
| CA-04, CA-05, RN-05 | `PrimeiroDiaDeTrabalhoApiTest` (cadastro e edição com data futura, cadastro sem data, data passada) |
| CA-06 | `MigracaoPrimeiroDiaDeTrabalhoTest` |
| CA-07 | `PrimeiroDiaDeTrabalhoApiTest.resumoNaoEsperaHorasAntesDoPrimeiroDia`; feriado e limites em `JornadaServicoPrimeiroDiaTest` |
| CA-16b (rep-p) | `InclusaoDeMarcacaoApiTest` (hoje: saída sem entrada e duas entradas recusadas) e `AnaliseDeMarcacoesTest` |