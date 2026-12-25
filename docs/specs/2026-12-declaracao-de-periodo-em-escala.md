# Spec: Declaração de período em escala

- **Status**: Implementada (backend na #171; tela do funcionário na #178). A tela do RH para cadastrar escalas é a #179.
- **Data**: 2026-12-16
- **ADRs relacionados**: reutiliza [`0008-inclusao-de-marcacao-esquecida-pelo-funcionario.md`](../adr/0008-inclusao-de-marcacao-esquecida-pelo-funcionario.md); as escalas vêm de [`2026-12-escalas-do-rh.md`](2026-12-escalas-do-rh.md).
- **Risco**: **Alto**. O funcionário grava, por conta própria e sem aprovação, até 124 marcações imutáveis (`tratamento_marcacao`) e os eventos de trilha correspondentes (`evento_arp`) num só pedido.

## Problema

Quem esquece vários dias precisa incluir cada marcação à parte (até seis por pedido). A escala já existe (#163), mas nada a usa. Além disso, a inclusão avulsa conferia o estado do dia sem bloquear a linha do funcionário: dois pedidos simultâneos liam o mesmo dia vazio e gravavam em dobro, e a duplicata é permanente, porque a tabela é imutável.

## Quem usa e o que pode fazer

| Perfil | Pode |
|---|---|
| Funcionário (com a chave ligada) | Declarar um período, em uma escala do **próprio estabelecimento**, para si |
| RH, Admin | Nada novo: não declaram em nome de outro |
| Auditor | Nada: somente leitura |

## Regras de negócio

- **RN-01** Só vale com `app.tratamento.inclusao-pelo-funcionario=true` (desligada por padrão). Desligada, a resposta é 403 e nada é gravado.
- **RN-02** A escala precisa estar **ativa e ser do estabelecimento do funcionário**. Escala de outro estabelecimento, desativada ou inexistente dá a mesma resposta (400 "Escala não encontrada."), sem revelar que ela existe.
- **RN-03** Cada dia de trabalho sem nenhuma marcação (original ou incluída) recebe quatro inclusões com os horários da escala, a mesma justificativa e o mesmo autor. São declaradas, ficam fora da cadeia de hash e são imutáveis. Cada uma deixa um evento `INCLUSAO_DE_MARCACAO` na trilha, na mesma transação.
- **RN-04** Dia de trabalho é o que a jornada considera (a partir do primeiro dia de trabalho; sem padrão em ciclo, sem fim de semana nem feriado). Com padrão, valem os dias do ciclo, e o dia em que a escala é mais longa que o esperado é pulado e listado ([spec do padrão](2026-12-padrao-de-jornada.md), RN-09). Dia que não é de trabalho não entra e não é listado. Dia com qualquer marcação é pulado por inteiro e listado com o motivo.
- **RN-05** Só o passado: o fim do período não pode ser depois de hoje, o início não pode ser anterior a 30 dias e o fim não é antes do início. A janela de 30 dias já limita o período a 31 dias e as inclusões a 124; não há outro teto. Se algum dos quatro horários da escala ainda não passou naquele dia (hoje, expediente em curso), o dia é pulado e listado.
- **RN-06** Uma justificativa só, de 10 a 500 caracteres. Se nenhum dia for preenchido, nada é gravado e a resposta lista os dias pulados.
- **RN-07** Todo pedido do mesmo funcionário bloqueia a linha dele antes de conferir o dia, tanto a declaração de período quanto a inclusão avulsa. Dois pedidos simultâneos nunca gravam o mesmo dia em dobro. O bloqueio espera até 5 s; passado esse prazo o pedido responde 409 ("Outra operação sua está em andamento"), não 500. Pedido inválido (justificativa, datas, janela) é recusado **antes** de segurar a linha.
- **RN-08** O período é lido uma vez (marcações do intervalo numa só consulta), sem consulta por dia. n esperado: no máximo 31 dias; teto de 124 inclusões por pedido.
- **RN-10** O evento de trilha de cada inclusão da declaração acrescenta `escala=<id>` ao detalhe, para a auditoria distinguir uma declaração em lote de inclusões avulsas. A justificativa nunca vai para a trilha.
- **RN-09** Horário que não existe no fuso da aplicação (mudança de horário de verão) recusa o pedido inteiro.

## Critérios de aceite

- **CA-01** (RN-03) Dois dias de trabalho vazios geram oito inclusões.
- **CA-02** (RN-04) Com um deles já marcado, esse dia é ignorado e o outro recebe as quatro inclusões.
- **CA-03** (RN-04, RN-06) Se todos os dias têm marcação, nada é gravado e a resposta lista os dias pulados.
- **CA-04** (RN-05) Período no futuro, início fora da janela de 30 dias ou fim antes do início: 400 e nada é gravado. O dia de 30 dias atrás e o fim em hoje são aceitos.
- **CA-05** (RN-02) Escala de outro estabelecimento, desativada ou inexistente: 400 e nada é gravado.
- **CA-06** (RN-06) Justificativa curta: 400 e nada é gravado.
- **CA-07** O auditor recebe 403 (com corpo válido).
- **CA-08** (RN-07) Dois pedidos simultâneos do mesmo dia deixam quatro inclusões, não oito. Dois pedidos simultâneos da mesma inclusão avulsa deixam uma só.
- **CA-09** (RN-01) Com a chave desligada: 403 e nada é gravado.
- **CA-11** (RN-04) Fim de semana e feriado do período não são preenchidos nem listados; dias antes do primeiro dia de trabalho também não.
- **CA-12** Corpo vazio, datas nulas ou malformadas e `escalaId` ausente: 400, nunca 500.
- **CA-13** (RN-07) Com a linha do funcionário ocupada por outra operação, o pedido responde 409.
- **CA-14** (RN-10) Cada inclusão da declaração tem `escala=<id>` na trilha e não tem a justificativa.
- **CA-10** (RN-05) Hoje, com o expediente em curso, o dia é pulado e nada é gravado; ontem, com os quatro horários já passados, grava as quatro.

## Contrato

- `POST /api/ponto/inclusoes/periodo` — o próprio funcionário. Corpo: `escalaId`, `inicio`, `fim`, `justificativa`. Resposta 200: `diasPreenchidos`, `diasIgnorados` (cada um com data e motivo), `inclusoes`.
- `GET /api/ponto/tipos-disponiveis` ganha o campo `estabelecimentoId` (ou `null` se o funcionário ainda não tem), para a tela listar as escalas do estabelecimento dele com `GET /api/escalas?estabelecimentoId=`.
- Contrato só cresce: nenhum campo nem rota existente muda.

## Tela do funcionário (#178)

No painel "Bater Ponto", dentro do bloco de inclusão (que só aparece com a chave ligada), o botão "Declarar período em escala" abre um formulário: escala (só as do estabelecimento do funcionário), de, até e justificativa. Estados: carregando as escalas, erro ao carregar, sem escala cadastrada (botão desabilitado e aviso), cadastro sem estabelecimento, sucesso e aviso. Quando nenhum dia entra, o resultado é um **aviso** (laranja) com os dias pulados e o motivo, não um sucesso. O botão fica desabilitado durante o envio. Todo texto vem do servidor por `textContent`.
- Sem migração: a V18 e a V19 já bastam.

## Riscos e rollback

- **Risco**: declaração indevida sem aprovação. O controle é a justificativa, a marca "Incluída" e a trilha, não a prevenção (como no ADR-0008). A chave continua **desligada** por padrão até a validação jurídica (#78, #80).
- **Risco**: duplicata por pedidos simultâneos, coberta pelo bloqueio da linha (RN-07). Linha imutável não se desfaz; por isso o teste de corrida é pré-condição.
- **Como testar**: critérios acima, contra PostgreSQL real; o relógio fixo cobre a RN-05 no teste unitário. A prova do bloqueio é por mutação (sem ele os dois testes de corrida falham), mas é probabilística.
- **Rollback**: desligar a chave e fazer novo deploy. As inclusões já gravadas continuam valendo, porque são imutáveis. Reverter o PR não exige nada no banco.

## Fora de escopo

A tela do RH para cadastrar escalas (#179), aprovação pelo RH, vínculo entre RH e estabelecimento (RN-12 da spec das escalas) e a parte jurídica do REP-P.

## Perguntas em aberto

| # | Pergunta | Dono | Resposta |
|---|---|---|---|
| P1 | Declarar um período inteiro com uma só justificativa e sem aprovação do RH é aceitável além do teste? Avisar RH e jurídico antes de ligar a chave | Kaique, RH, jurídico | |
| P2 | A declaração não conhece ausências (folga, férias, atestado, licença) nem turnos que não seguem segunda a sexta (6x1, 12x36): todo dia de trabalho do calendário recebe as quatro marcações. O controle é só a justificativa. Aceitável? Se não, a escala precisa de dias da semana e há que ligar ausências | Kaique, RH, jurídico | |
| P3 | Os horários vêm da escala e o esperado vem da carga do funcionário: uma escala de 10 h contra carga de 8 h soma 2 h por dia ao banco de horas, sem aprovação. Comparar a duração da escala com a carga, só avisar ou aceitar? | Kaique, RH, jurídico | |

## Rastreabilidade

| Critério | Teste |
|---|---|
| CA-01 | `DeclaracaoDePeriodoApiTest.periodoEDiaJaMarcado` |
| CA-02 | `DeclaracaoDePeriodoApiTest.periodoEDiaJaMarcado` |
| CA-03 | `DeclaracaoDePeriodoApiTest.nadaGravadoQuandoNenhumDiaEPreenchido` |
| CA-04 | `DeclaracaoDePeriodoApiTest.recusaFuturoJanelaEPeriodoLongo`, `fronteirasDaJanela` |
| CA-05 | `DeclaracaoDePeriodoApiTest.escalaQueNaoServe` |
| CA-06 | `DeclaracaoDePeriodoApiTest.justificativaObrigatoria` |
| CA-07 | `DeclaracaoDePeriodoApiTest.auditorNaoDeclara` |
| CA-08 | `DeclaracaoDePeriodoApiTest.periodoEmDobro`, `InclusaoDeMarcacaoApiTest.inclusaoEmDobro` |
| CA-09 | `InclusaoDeMarcacaoDesligadaTest.chaveDesligadaRecusaOPeriodo` |
| CA-10 | `DeclaracaoDePeriodoRelogioTest` |
| CA-11 | `DeclaracaoDePeriodoApiTest.soDiasDeTrabalho`, `antesDoPrimeiroDia` |
| CA-12 | `DeclaracaoDePeriodoApiTest.entradaInvalida` |
| CA-13 | `DeclaracaoDePeriodoApiTest.bloqueioOcupado` |
| CA-14 | `DeclaracaoDePeriodoApiTest.trilhaComAEscala` |
| Campo `estabelecimentoId` | `DeclaracaoDePeriodoApiTest.tiposDisponiveisTrazOEstabelecimento` |
| Tela (#178) | Conferida no Chromium com banco descartável (formulário, sucesso, aviso, sem escala, erro, celular de 390 px, ordem do Tab); **sem teste automatizado de navegador** (o `FrontSemInlineTest` só confere a CSP) |
| RN-09 | **SEM TESTE** (exige relógio fixo numa data de mudança de horário) |
