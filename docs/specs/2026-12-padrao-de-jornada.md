# Spec: Jornada por dia da semana e em ciclo

- **Status**: Implementada (aprovada em 19/12/2026)
- **Data**: 2026-12-19
- **Issue**: #149
- **ADRs**: [0013](../adr/0013-padrao-de-jornada-em-ciclo.md)
- **Risco**: **Alto** (migração, contrato de API, e o cálculo que gera o banco de horas)

## Problema

O esperado é sempre a carga semanal dividida por 5, de segunda a sexta. Quem trabalha sábado meio período, em 6x1 ou em 12x36 tem o total da semana certo, mas o saldo de um dia ou de um período parcial errado, e a declaração de período grava marcações em dias que não são os dele.

## Quem usa e o que pode fazer

| Perfil | Pode |
|---|---|
| RH, Admin (`FUNCIONARIO_CRUD`) | Definir, alterar e remover o padrão de jornada de um funcionário |
| Auditor | Nada novo: não acessa o cadastro de funcionários |
| Funcionário | Ver o próprio esperado; não altera o padrão |

## Regras de negócio

- **RN-01** Um padrão de jornada tem: os minutos esperados em cada dia de um ciclo de 2 a 28 dias (cada um de 0 a 1440, ao menos um maior que zero), a data de referência (primeiro dia do ciclo) e se o feriado abate o esperado.
- **RN-02** O esperado de uma data é o valor da posição dela no ciclo, contada a partir da referência, para antes e para depois dela.
- **RN-03** Vigência sem padrão continua como hoje: carga ÷ 5, de segunda a sexta, menos os feriados.
- **RN-04** Com "feriado abate" ligado, feriado nacional ou do estabelecimento zera o esperado do dia. Desligado, o feriado segue o ciclo. Ponto facultativo continua só avisando.
- **RN-05** Antes do primeiro dia de trabalho não há esperado.
- **RN-06** O padrão segue a vigência da carga: no cadastro vale desde sempre; na alteração, a partir de hoje ou de uma data futura. O passado não é recalculado, e cada dia usa a vigência que valia nele.
- **RN-07** Com padrão, a carga semanal é a média do ciclo (soma dos minutos × 7 ÷ dias do ciclo, em horas, com 2 casas) e precisa ficar entre 1 e 60 horas. Enviar padrão e carga diferente no mesmo pedido dá 400.
- **RN-08** Alterar só a carga quando a vigência daquela data tem padrão dá 400. Para voltar à regra de segunda a sexta, o pedido diz que remove o padrão e informa a carga.
- **RN-09** A declaração de período segue o padrão: preenche os dias com esperado maior que zero. Para quem tem padrão, o dia em que a escala de turno é **mais longa** que o esperado é pulado e listado com o motivo. Para quem não tem padrão, nada muda.
- **RN-10** A migração não converte ninguém e não muda nenhum saldo.

## Exemplos

| Caso | Ciclo (minutos) | Feriado abate | Média semanal |
|---|---|---|---|
| 8h de segunda a sexta e 4h no sábado | 480, 480, 480, 480, 480, 240, 0 | sim | 44 h |
| 6x1 de 7h20 | 440 seis vezes, 0 | sim | 44 h |
| 12x36 diurno, 11h trabalhadas | 660, 0 | não | 38,5 h |

No 6x1 modelado assim a folga cai sempre no mesmo dia da semana. Folga que roda usa um ciclo de 7 dias por vigência, ou um ciclo maior que descreva o rodízio.

## Critérios de aceite

- **CA-01** (RN-03, RN-10) Sem padrão, o esperado de qualquer período é idêntico ao de antes da mudança, e a migração não preenche nenhuma linha.
- **CA-02** (RN-01, RN-02) Sábado de 4h: a semana dá 44 h, o sábado 4h e o domingo zero.
- **CA-03** (RN-02) Ciclo de 2 dias atravessando mês e ano alterna 11h e zero, inclusive em datas anteriores à referência.
- **CA-04** (RN-04) Feriado num dia de trabalho zera o esperado com "abate" ligado e não muda com ele desligado.
- **CA-05** (RN-05, RN-06) Padrão agendado para uma quinta: segunda a quarta seguem a regra anterior, quinta em diante o padrão. Data no passado dá 400 e nada muda.
- **CA-06** (RN-01, RN-07) Ciclo com 1 ou 29 dias, minuto negativo ou acima de 1440, tudo zero, referência ausente ou média fora de 1 a 60: 400 e nada é gravado. O banco também recusa o ciclo inválido.
- **CA-07** (RN-07) A resposta traz a média como carga semanal.
- **CA-08** (RN-08) Alterar só a carga de quem tem padrão dá 400; removendo o padrão com a carga, passa.
- **CA-09** Só `FUNCIONARIO_CRUD` altera (403 para funcionário e auditor; sem login, 401).
- **CA-10** (RN-09) Declaração de quem é 12x36 preenche só os dias de trabalho do ciclo; no sábado de 4h com escala de 8h o dia é pulado com o motivo.

## Contrato e dados

- **API (só cresce)**: `padraoDeJornada` `{minutosPorDia: [...], referencia: "AAAA-MM-DD", feriadoAbate: true}` opcional no cadastro e na alteração; `removerPadraoDeJornada` na alteração; na resposta, `padraoDeJornada` (o de hoje, ausente se não houver) e `proximoPadraoDeJornada`. A vigência usa o campo atual `cargaVigenteDesde`.
- **Migração V22**: em `jornada_funcionario`, três colunas opcionais (`minutos_por_dia SMALLINT[]`, `referencia_do_ciclo DATE`, `feriado_abate BOOLEAN`), com CHECK de que as três vêm juntas e de que o ciclo respeita a RN-01.
- **Não muda**: marcações, NSR, cadeia de hash, trilha e a escala de turno.

## Fora de escopo

- Turno que atravessa a meia-noite; o expediente continua até 23:30.
- Adicional noturno, de feriado ou de domingo, descanso semanal remunerado e controle de intervalo.
- Padrão compartilhado por estabelecimento ou cargo (cada funcionário tem o seu).
- Ausências (férias, atestado, licença).
- Vigência da escala de turno (#226).
- Evento de trilha na troca de jornada: a troca de carga também não tem hoje; entra com os eventos de cadastro (T6b da spec do REP-P).

## Perguntas em aberto

| # | Pergunta | Dono | Resposta (data) |
|---|---|---|---|
| P1 | Há turno que passa da meia-noite? | Kaique | Não, por enquanto: todos começam e terminam no mesmo dia (19/12/2026) |
| P2 | No 12x36, o feriado conta como dia normal? | Kaique, jurídico | Sim (`feriadoAbate` desligado na opção 12x36), confirmado em 19/12/2026. Falta o jurídico ou a convenção coletiva confirmar (art. 59-A da CLT) |
| P3 | Pular na declaração o dia em que a escala é mais longa que o esperado (RN-09) é o desejado? | Kaique, RH | Sim (19/12/2026); a alternativa era gravar e gerar hora extra sem aprovação |
| P4 | Quais formatos a operação usa de fato? Não muda o modelo; define os atalhos da tela | Kaique, RH | Sem resposta; a tela saiu com os atalhos 12x36 e 6x1 (19/12/2026) |

Esta spec não afirma conformidade legal.

## Riscos e rollback

- **Saldo errado sem aviso** é o maior risco: o CA-01 é condição para mesclar a T1.
- **Sem retroativo**: quem já existe e trabalha em outro formato fica em segunda a sexta até o padrão ser lançado. Convém entregar antes de haver dados reais.
- **Rollback**: voltar o código. A versão anterior sobe contra a V22 e calcula carga ÷ 5; as colunas ficam. Se ela alterar a carga de quem tem padrão, o padrão fica desatualizado: conferir antes de voltar a avançar.
- **Antes de mesclar a T1**: backup do staging e ensaio do jar anterior contra o banco migrado.

## Tarefas

| # | Tarefa (um PR, base `develop`) | Critérios | Status | PR |
|---|---|---|---|---|
| T1 | V22 e cálculo do esperado por padrão, sem API | CA-01 a CA-05 | Entregue | #228 |
| T2 | API: definir, alterar, remover e responder o padrão | CA-06 a CA-09 | Entregue | #229 |
| T3 | Declaração de período segue o padrão | CA-10 | Entregue | #232 |
| T4 | Tela: segunda a sexta, por dia da semana, em ciclo | conferida no navegador | Entregue | |

## Rastreabilidade

| Critério | Teste |
|---|---|
| CA-01 | `PadraoDeJornadaTest.semPadraoNadaMuda`, `MigracaoPadraoDeJornadaTest.ninguemEConvertido` |
| CA-02 | `PadraoDeJornadaTest.sabadoDeQuatroHoras`, `PadraoDeJornadaPersistenciaTest.gravaECalcula` |
| CA-03 | `PadraoDeJornadaTest.cicloDeDoisDias` |
| CA-04 | `PadraoDeJornadaTest.feriadoNoCiclo` |
| CA-05 | `PadraoDeJornadaTest.padraoNoMeioDaSemana` `PadraoDeJornadaApiTest.agendadoEPassado` |
| CA-06 | domínio e banco: `PadraoDeJornadaTest.cicloInvalido`, `PadraoDeJornadaPersistenciaTest.bancoRecusa`, `PadraoDeJornadaApiTest.invalido` |
| CA-07 | `PadraoDeJornadaApiTest.defineEResponde`, `cadastroComPadrao` |
| CA-08 | `PadraoDeJornadaApiTest.removerPadrao`, `cargaJuntoDoPadrao` |
| CA-09 | `PadraoDeJornadaApiTest.soQuemGerencia` |
| CA-10 | `DeclaracaoDePeriodoApiTest.padraoPreencheOsDiasDoCiclo`, `escalaMaisLongaQueODiaEPulada` |
