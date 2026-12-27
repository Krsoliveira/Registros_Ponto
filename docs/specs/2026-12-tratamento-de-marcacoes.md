# Spec: Tratamento de marcações (desconsiderar e substituir)

- **Status**: Tarefas 5c a 5f concluídas em `develop` (#165). A chave é desligada por padrão e a questão jurídica segue aberta
- **Data**: 2026-12-02; adaptada a este projeto em 2026-12-17
- **ADRs relacionados**: [`0002-modelo-da-arp.md`](../adr/0002-modelo-da-arp.md), [`0008-inclusao-de-marcacao-esquecida-pelo-funcionario.md`](../adr/0008-inclusao-de-marcacao-esquecida-pelo-funcionario.md), [`0010-desconsideracao-de-marcacao-pelo-rh.md`](../adr/0010-desconsideracao-de-marcacao-pelo-rh.md)
- **Spec de origem**: tarefa T7 (RN-08, CA-10, CA-11, P5, P6, P9) de [`2026-11-rep-p-registro-imutavel.md`](2026-11-rep-p-registro-imutavel.md)
- **Risco**: **Alto**. Migração nova (V20), tabela imutável nova, permissão nova, endpoint de escrita com autorização, efeito retroativo em horas e banco de horas, e pendência jurídica. Riscos e rollback na seção própria.

## Problema

Uma marcação errada, como um tipo incorreto às 07:10, permanece gravada. A spec do registro imutável prevê o tratamento (RN-08, CA-10, CA-11) e a permissão `TRATAR_MARCACAO` (premissa P5: ADMIN e RH). O fluxo de substituição permite desconsiderar a marcação e incluir a correta, mantendo o registro original.

## Quem usa e o que pode fazer

| Perfil / permissão | Pode |
|---|---|
| ADMIN e RH com `TRATAR_MARCACAO` | Desconsiderar marcações e substituir (desconsiderar mais incluir), das outras pessoas, dentro de 30 dias |
| RH sem a permissão | Nada (403) |
| Funcionário (nunca recebe a permissão) | Nada; só vê as próprias marcações, com as desconsideradas riscadas e o motivo |
| Auditor | Nada; só leitura, com as desconsideradas riscadas e o motivo |
| Qualquer um, sobre as próprias marcações | Nada: ninguém trata as próprias |

## Regras de negócio

- **RN-01** Só quem tem `TRATAR_MARCACAO` trata marcações. ADMIN e RH a recebem por padrão; os perfis funcionário e auditor **não podem** recebê-la (o serviço recusa e o banco tem CHECK). Funcionário e auditor recebem 403.
- **RN-02** Ninguém trata as próprias marcações, e só conta vinculada a um funcionário trata: a conta sem funcionário (como o `admin` inicial) recebe 403, para a trilha sempre identificar uma pessoa do quadro (#204).
- **RN-03** O fluxo principal é **substituir**: desconsiderar a marcação errada e incluir a certa na mesma operação, tudo ou nada. **Desconsiderar** sozinho só é aceito quando não deixa o dia incompleto (ver RN-07).
- **RN-04** A marcação desconsiderada **não some nem muda**: a original continua intacta e na cadeia de hash (NSR e hash intactos; a verificação da cadeia não é afetada). Aparece riscada, com o motivo, no histórico, no relatório e na auditoria, para funcionário, RH e auditor.
- **RN-05** Cada marcação (original ou inclusão) tem no máximo uma desconsideração. Não há desfazer: a tabela é imutável, e corrigir uma desconsideração é incluir a marcação de novo.
- **RN-06** O motivo é um só por pedido, de 10 a 500 caracteres, e fica só na tabela, nunca no log nem na trilha. Precisa ter ao menos uma letra ou um número e não aceita caracteres de controle além de quebra de linha e tabulação (a mesma regra vale para a justificativa da inclusão). O instante do registro é o do servidor, nunca o do cliente.
- **RN-07** Coerência: a operação não pode piorar nenhum dia afetado (não deixar mais marcações sem par do que antes). Reaproveita `AnaliseDeMarcacoes` e a regra da inclusão (ADR-0008). Na desconsideração, o dia de hoje com a saída final já batida conta como dia fechado.
- **RN-08** Janela de 30 dias (`JanelaDeTratamento.DIAS`, a mesma da inclusão), para o alvo da desconsideração e para as novas inclusões. Inclusão só no passado.
- **RN-09** Atomicidade: se qualquer parte falha (inclusão recusada, trilha, validação), nada é desconsiderado nem incluído.
- **RN-10** Efeito no cálculo: tudo o que calcula passa por `MarcacoesEfetivas`, que passa a excluir as desconsideradas: banco de horas, resumo, painel, pendências e tipos disponíveis do dia. Leituras diretas tratadas à parte: histórico (`listarRegistros`), `AuditoriaServico` a lista de inclusões (`InclusaoDeMarcacaoServico.listar`) e a consulta `countFuncionariosComPontoAberto` do painel. Para exibição, uma variante devolve também as desconsideradas, marcadas. Exceção: o **início** do banco de horas é a primeira marcação registrada (original ou incluída), mesmo desconsiderada, porque o funcionário já trabalhava ali; desconsiderar o primeiro dia não adia o esperado nem zera o banco (#203).
- **RN-11** Trilha: `MARCACAO_DESCONSIDERADA` por alvo e `INCLUSAO_DE_MARCACAO` por inclusão (autor = quem trata), na mesma transação. Sem trilha, nada é gravado (fail-closed).
- **RN-12** Um pedido por vez por funcionário: bloqueio pessimista do funcionário antes de conferir, como a marcação e, desde 2026-12-02, a inclusão e a declaração de período.
- **RN-13** Imutabilidade no banco: `desconsideracao_marcacao` só aceita inserção (gatilho `bloquear_alteracao()` e `REVOKE` de UPDATE, DELETE e TRUNCATE do papel `registro_ponto_app`; entra em `PapelDoBancoGuarda.TABELAS_IMUTAVEIS`).
- **RN-14** Chave `app.tratamento.desconsideracao-pelo-rh` (`TRATAMENTO_DESCONSIDERACAO_PELO_RH`), desligada por padrão. Desligada, criar tratamento dá 403; as desconsiderações já gravadas continuam valendo.
- **RN-15** O funcionário não desfaz o tratamento: no dia que tem marcação desconsiderada, a inclusão dele é recusada e a declaração de período pula o dia. O RH com `TRATAR_MARCACAO` pode incluir nesse dia, inclusive **só incluir**, sem desconsiderar, para corrigir um engano (as regras RN-07 e RN-08 continuam valendo).
- **RN-16** Cada pedido do RH tem um identificador (`pedido_id`), gravado nas desconsiderações e nas inclusões dele: é a ligação entre a marcação desconsiderada e a que a substituiu.
- **RN-17** Só o ADMIN cria, promove, rebaixa ou redefine a senha de uma conta RH (#196). Rebaixar entra porque, sem isso, bastaria rebaixar a conta e redefinir a senha em seguida. Quem tem o cadastro continua corrigindo dados, desativando e reativando contas RH.

## Critérios de aceite

- **CA-01** (RN-01) Dado funcionário, auditor ou RH sem `TRATAR_MARCACAO`, quando tenta criar tratamento (com corpo válido), então recebe 403 e nada é gravado.
- **CA-02** (RN-01) Dado ADMIN ou RH com `TRATAR_MARCACAO` e a chave ligada, quando trata marcação de outro funcionário, então a API aceita.
- **CA-03** (RN-14) Dado a chave desligada, quando o RH com permissão cria tratamento, então recebe 403 e nada é gravado; as desconsiderações já gravadas continuam fora do cálculo.
- **CA-04** (RN-02) Dado um RH ou ADMIN, quando tenta tratar marcação da própria matrícula, então a API recusa e nada é gravado.
- **CA-05** (RN-05) Dado uma marcação já desconsiderada, quando alguém tenta desconsiderá-la de novo, então a API recusa; vale para marcação original e para inclusão.
- **CA-06** (RN-06) Dado motivo com menos de 10 ou mais de 500 caracteres, quando o RH trata, então a API recusa; com 10 e com 500, aceita.
- **CA-07** (RN-08) Dado alvo com mais de 30 dias, ou inclusão fora da janela ou no futuro, quando o RH trata, então a API recusa e nada é gravado; no limite de 30 dias, aceita.
- **CA-08** (RN-07) Dado um dia com a sequência entrada, intervalo, retorno e saída completa, quando o RH só desconsidera uma delas, então a API recusa (o dia ficaria incompleto) e nada é gravado.
- **CA-09** (RN-03, RN-07) Dado uma marcação com tipo errado às 07:10, quando o RH substitui por outra com o tipo certo (ou o horário certo), então a errada fica desconsiderada, a certa fica incluída e o dia fica coerente.
- **CA-10** (RN-09) Dado um substituir cuja inclusão é recusada, quando o RH envia o pedido, então nada é desconsiderado.
- **CA-11** (RN-10) Dado uma marcação desconsiderada, então as horas do dia, o banco de horas, o resumo, o painel (inclusive pontos abertos), as pendências e os tipos disponíveis do dia deixam de contá-la.
- **CA-12** (RN-04) Dado uma marcação desconsiderada, então a original continua intacta (NSR, hash e dados) e a verificação da cadeia segue válida.
- **CA-13** (RN-11) Dado um tratamento aceito, então há um evento `MARCACAO_DESCONSIDERADA` por alvo e um `INCLUSAO_DE_MARCACAO` por inclusão, com o login de quem trata, e nenhum deles traz o motivo. Pedido recusado não deixa evento.
- **CA-14** (RN-11) Dado que a trilha falha, quando o RH trata, então a API responde erro e nada fica gravado.
- **CA-15** (RN-12) Dado dois tratamentos simultâneos do mesmo funcionário sobre o mesmo alvo, então só um é aceito e fica uma desconsideração; dois pedidos simultâneos nunca gravam inclusão em dobro.
- **CA-16** (RN-13) Dado o papel da aplicação no banco, quando tenta UPDATE, DELETE ou TRUNCATE em `desconsideracao_marcacao`, então o banco recusa; a guarda de papéis inclui a tabela.
- **CA-17** (RN-04) Dado uma marcação desconsiderada, quando funcionário, RH ou auditor veem o histórico, o relatório ou a auditoria, então ela aparece riscada, com o motivo, e não some.
- **CA-18** (contrato) Dado o contrato anterior, então nenhum campo existente é removido ou muda; os campos novos `desconsiderada` e `motivoDaDesconsideracao` só aparecem a mais nas listas.
- **CA-19** (RN-01) Dado a V20 aplicada, então ADMIN e RH têm `TRATAR_MARCACAO` por padrão e o auditor nunca.
- **CA-20** (RN-01) Dado um ADMIN configurando permissões, quando tenta dar `TRATAR_MARCACAO` ao perfil funcionário ou auditor, então a API recusa e nada muda.
- **CA-21** (RN-15) Dado um dia com marcação desconsiderada, quando o funcionário tenta incluir qualquer marcação nele ou declarar o período que o contém, então nada é gravado para esse dia.
- **CA-22** (RN-15) Dado um dia com marcação desconsiderada, quando o RH só inclui uma marcação, sem desconsiderar, então ela é aceita se não piorar o dia.
- **CA-23** (RN-16) Dado um substituir aceito, então a desconsideração e a inclusão têm o mesmo `pedido_id`.
- **CA-24** (RN-17) Dado um RH ou funcionário com o cadastro, quando tenta criar, promover, rebaixar ou redefinir a senha de uma conta RH, então recebe 403 e nada muda; o pedido "Esqueci minha senha" de uma conta RH só aparece para o ADMIN.
- **CA-25** (RN-01, RN-02, RN-08, RN-14) Dado o RH com `TRATAR_MARCACAO` e a chave ligada, quando lê as marcações de outra pessoa (`GET /api/ponto/tratamentos/marcacoes?matricula=`), então recebe só as dos últimos 30 dias, com a desconsiderada marcada e sem NSR, hash, coordenada nem local; sem a permissão, com a chave desligada, para a própria matrícula ou por conta sem funcionário, recebe 403.

## Contrato e dados

- Migração `V20` (aditiva):
  - `tratamento_marcacao` ganha `pedido_id` (nulo).
  - Tabela `desconsideracao_marcacao`: `id`, `pedido_id`, `funcionario_id`, `registro_ponto_id` (nulo, FK `registros_ponto`), `tratamento_id` (nulo, FK `tratamento_marcacao`) com CHECK de exatamente um dos dois; `motivo` VARCHAR(500) com CHECK de pelo menos 10 caracteres; `instante_registro` TIMESTAMPTZ (servidor); `ator_usuario_id`; `ator_login` (cópia do login no momento); UNIQUE parcial por alvo (uma desconsideração por marcação).
  - Só inserção: gatilho `bloquear_alteracao()` e `REVOKE` de UPDATE, DELETE e TRUNCATE do papel `registro_ponto_app`.
  - Amplia o CHECK de tipo de `evento_arp` com `MARCACAO_DESCONSIDERADA` e o CHECK de recurso de `permissoes_perfil` com `TRATAR_MARCACAO` (ADMIN e RH por padrão; auditor nunca, como já é para `FUNCIONARIO_CRUD`).
- `POST /api/ponto/tratamentos`, protegido por `TRATAR_MARCACAO`. Corpo: `{ matricula, desconsiderar: [{ origem: "REGISTRO" | "INCLUSAO", id }], incluir: [{ tipoMarcacao, dataHora }], motivo }`. Resposta: o resultado, com as marcações desconsideradas e as incluídas.
- `GET /api/ponto/tratamentos/marcacoes?matricula=` (5f-1), protegido por `TRATAR_MARCACAO` e pela chave: lista `{ id, origem, tipoMarcacao, tipoLabel, horaMarcacao, desconsiderada, motivoDaDesconsideracao }` de hoje e dos 30 dias anteriores, em ordem decrescente de hora. Aceita paginação com total em `X-Total-Count` e retorna até 300 itens sem parâmetros de paginação (#219). Em `tipos-disponiveis`, `tratamentoDeMarcacaoHabilitado` diz só se a chave está ligada: a permissão a tela confere à parte. Parâmetro obrigatório ausente passa a dar 400 em toda a API (antes, 500).
- Limites e respostas do `POST` (5c): até 6 marcações por pedido, o mesmo teto da inclusão; marcação repetida no pedido, de outra pessoa, inexistente, fora da janela ou já desconsiderada dá 400; tratar as próprias dá 403. Com `incluir` (5d): até 6 inclusões por pedido, no passado e na janela de 30 dias; `desconsiderar` pode ir vazio (só incluir), e pedido sem nenhuma das duas listas dá 400. O motivo vale também como justificativa de cada inclusão. O dia é conferido já sem os alvos e com as novas (RN-07), e marcação nova igual a uma que já existe dá 400. O RH só inclui para outra pessoa (403 para si) e o funcionário precisa ter cadastro completo (estabelecimento). Trocar uma marcação por outra de mesma hora e tipo também dá 400, porque não corrige nada (premissa do 5d-2). A resposta traz `incluidas`, com as marcações gravadas, além de `desconsideradas`. O histórico de um funcionário desativado também pode ser tratado.
- Leitura rígida do corpo do `POST` (#205): campo desconhecido, número como texto (`"12"`), decimal onde se espera inteiro (`12.9`) e texto onde se espera número dão 400 com "Corpo da requisição inválido.", sem eco do valor. Teste: `TratamentoDeMarcacaoApiTest.corpoRigido`.
- Campos novos nas listas (histórico `/api/ponto/registros`, histórico recente do painel `/api/dashboard/funcionario`, resumo `/api/ponto/resumo`, inclusões `/api/ponto/inclusoes`, auditoria `/api/auditoria/marcacoes` e `/inclusoes`): `desconsiderada` (boolean, `false` por padrão) e `motivoDaDesconsideracao` (texto ou nulo). A marcação desconsiderada continua na lista, marcada. No resumo ela entra só para exibição: total de horas, horas extras, pendências e banco continuam calculados sem ela. Não se expõe quem desconsiderou nem quando. O motivo nunca vai para log nem para a trilha.
- Contrato só cresce: nada é removido.
- Chave: `app.tratamento.desconsideracao-pelo-rh` (`TRATAMENTO_DESCONSIDERACAO_PELO_RH`), desligada por padrão.

## Fora de escopo

- O funcionário pedir a correção, com aprovação do RH (segunda fase; P4).
- Desfazer uma desconsideração (a tabela é imutável; inclui-se a marcação de novo).
- Alterar ou apagar a marcação original.
- Relatório de tratamentos para o RH e o auditor (P3).

## Riscos e rollback

- **Riscos**:
  - Jurídico: art. 74 e REP-P; P6 e P9 da spec do registro imutável (P1 abaixo).
  - Abuso pelo RH: mitigado por permissão própria, motivo obrigatório, trilha, janela de 30 dias e chave desligada em produção.
  - Saldos de banco de horas mudam retroativamente nos dias tratados, e não há desfazer.
  - Corrida entre dois tratamentos (mitigada pela RN-12).
- **Impactos**: `desconsideracao_marcacao` e `evento_arp` recebem linhas; `MarcacoesEfetivas`, histórico, auditoria e a contagem do painel passam a considerar as desconsideradas.
- **Como testar**: critérios acima, contra PostgreSQL real; testes de corrida e de autorização conferidos por mutação manual.
- **Rollback**:
  - Desligar a chave (`TRATAMENTO_DESCONSIDERACAO_PELO_RH=false`) impede novas desconsiderações; as existentes continuam valendo.
  - Reverter só o código com desconsiderações já gravadas faria a versão antiga contar de novo as marcações erradas e mudaria saldos: manter o filtro de leitura ou restaurar o backup anterior à V20.
  - A V20 é aditiva e pode ficar. Rollback de banco inteiro: restaurar o backup anterior à migração (o Flyway não desfaz).
  - Aplicação (Railway): antes de publicar uma versão anterior à V20, fechar as linhas `TRATAR_MARCACAO` de `permissoes_perfil` (ver o ADR-0010).

## Perguntas em aberto

| # | Pergunta | Dono | Resposta (data) |
|---|---|---|---|
| P1 | O jurídico aceita desconsiderar como tratamento (art. 74)? Liga a P6 e P9 da spec do registro imutável. Enquanto isso, a chave fica desligada em produção | Kaique, jurídico | |
| P2 | Prazo maior que 30 dias para o RH? | Kaique, RH | |
| P3 | Relatório de tratamentos para o RH e para o auditor? | Kaique, RH | |
| P4 | Segunda fase: o funcionário pede a correção e o RH aprova? | Kaique | |
| P5 | A desconsideração deve guardar a ligação com a inclusão que a substitui? | Kaique | 2026-12-17: sim, por `pedido_id` (RN-16) |
| P6 | Só o ADMIN pode criar, promover ou redefinir a senha de uma conta RH? | Kaique | 2026-12-17: sim (RN-17, #196) |
| P7 | Até onde bloquear o funcionário, e o RH pode só incluir? | Kaique | 2026-12-17: dia inteiro; o RH pode só incluir (RN-15) |
| P8 | O motivo é texto livre, imutável e visível ao funcionário, ao RH e ao auditor: pode receber dado de saúde ou de terceiro | Kaique, jurídico | |
| P9 | O banco de horas começa na primeira marcação original, mesmo desconsiderada? | Kaique | Sim, decidido em 17/12/2026 e entregue na #203 |
| P10 | Tratar exige conta com funcionário vinculado? | Kaique | Sim, decidido em 17/12/2026 e entregue na #204 |

## Tarefas

| # | Tarefa | CA | Status |
|---|---|---|---|
| 5a | ADR-0010, spec, V20, permissão e imutabilidade no banco | CA-16, CA-19, CA-20 | Feito |
| 5b | O cálculo deixa de contar a desconsiderada (painel inclusive, #194); o funcionário não mexe no dia tratado | CA-11, CA-12, CA-21 | Feito |
| #196 | Só o ADMIN administra contas RH (antes do 5c) | CA-24 | Feito |
| 5c | API para desconsiderar, com autorização, trilha e chave | CA-01 a CA-08, CA-13 a CA-15 | Feito (#207) |
| 5d | API para substituir e para só incluir | CA-09, CA-10, CA-22, CA-23 | Feito (#216) |
| 5e-1 | API: histórico, resumo, inclusões e auditoria devolvem `desconsiderada` e `motivoDaDesconsideracao` | CA-17, CA-18 | Feito (#217) |
| 5e-2 | Tela: a marcação desconsiderada aparece riscada, com o selo e o motivo em texto (histórico recente do painel, relatório, minhas inclusões e auditoria) | CA-17 | Feito (#218) |
| 5f-1 | API: o RH lê as marcações de outra pessoa para escolher o que tratar | CA-25 | Feito (#220) |
| 5f-2 | Tela do RH: desconsiderar, substituir ou só incluir, com prévia, confirmação e o aviso sobre o motivo (P8) | CA-17 | Feito (#221) |

## Rastreabilidade

Cada PR acrescenta aqui os testes dos critérios que entrega.

| Critério | Teste |
|---|---|
| CA-01 | `TratamentoDeMarcacaoApiTest.semPermissao` |
| CA-02 | `TratamentoDeMarcacaoApiTest.rhEAdminTratam` |
| CA-03 | `TratamentoRecusadoTest.chaveDesligada` (as já gravadas continuam fora do cálculo: `DesconsideracaoNoCalculoTest`, que roda com a chave desligada) |
| CA-04 | `TratamentoDeMarcacaoApiTest.propriasMarcacoes` e `contaSemFuncionario` |
| CA-05 | `TratamentoDeMarcacaoApiTest.umaDesconsideracaoPorMarcacao` |
| CA-06 | `TratamentoDeMarcacaoApiTest.motivo` |
| CA-07 | `TratamentoDeMarcacaoApiTest.janela`, `SubstituicaoDeMarcacaoApiTest.inclusaoRecusadaDerrubaTudo` (futuro e fora da janela) |
| CA-08 | `TratamentoDeMarcacaoApiTest.diaNaoPiora`, `diaDeHojeEncerradoNaoPerdeASaida`, `doisDias` |
| CA-13 | `TratamentoDeMarcacaoApiTest.trilha`, `diaNaoPiora`, `tudoOuNada`; `SubstituicaoDeMarcacaoApiTest.trilhaDaInclusao` |
| CA-17 | `DesconsideradasNasListasTest` (histórico, painel, resumo, inclusões, auditoria); a tela foi conferida no Chromium (1280 e 390 px) com o funcionário e o auditor; a tela do RH, com os três fluxos, a recusa de dia incompleto e o menu oculto para funcionário e auditor |
| CA-18 | `DesconsideradasNasListasTest.semTratamento` (padrão `false` e motivo nulo) |
| CA-25 | `MarcacoesParaTratarApiTest`; `MarcacoesParaTratarChaveDesligadaApiTest` |
| CA-14 | `TratamentoSemTrilhaTest.trilhaFalhaDesfazATudo`, `trilhaDaInclusaoFalhaDesfazATudo` |
| CA-09 | `SubstituicaoDeMarcacaoApiTest.substituir`, `trocaQuePioraODia` |
| CA-10 | `SubstituicaoDeMarcacaoApiTest.inclusaoRecusadaDerrubaTudo`; `TratamentoSemTrilhaTest.trilhaDaInclusaoFalhaDesfazATudo` |
| CA-22 | `SubstituicaoDeMarcacaoApiTest.soIncluir`, `soIncluirQuePioraODia`, `naoIncluiParaSiMesmo` |
| CA-23 | `SubstituicaoDeMarcacaoApiTest.substituir` |
| CA-15 | `TratamentoDeMarcacaoApiTest.simultaneos`, `simultaneosEmAlvosDiferentes` |
| CA-11 | `DesconsideracaoNoCalculoTest` (horas e banco de horas, pendências, tipos disponíveis, pontos abertos, painel do funcionário, inclusão desconsiderada) |
| CA-12 | `DesconsideracaoNoCalculoTest.originalIntactaECadeiaValida` |
| CA-16 | `DesconsideracaoNoBancoTest.imutavel`, `marcacaoDeOutraPessoa`; `PapelDoBancoGuardaTest.updateNasDesconsideracoes` |
| CA-19 | `DesconsideracaoNoBancoTest.permissaoPadrao` |
| CA-20 | `AutorizacaoPorPerfilTest.tratarMarcacaoNaoVaiParaFuncionario`; `DesconsideracaoNoBancoTest.funcionarioNuncaNoBanco` |
| CA-21 | `DesconsideracaoNoCalculoTest.diaTratadoRecusaInclusao`; `DeclaracaoDePeriodoApiTest.diaTratadoFicaDeFora` |

## Paginação da consulta do RH (#219)

`GET /api/ponto/tratamentos/marcacoes` aceita `pagina` a partir de zero e `tamanho` de 1 a 300. A resposta continua sendo um array e informa o total em `X-Total-Count`. Sem os parâmetros, clientes antigos recebem até 300 itens. Com paginação e sem tamanho, o padrão é 100.

A consulta reúne registros originais e inclusões, inclusive os desconsiderados. A ordem é hora decrescente, origem crescente e ID decrescente. O total e a página são lidos na mesma transação com leitura repetível. A tela mantém a seleção entre páginas e a limpa ao trocar de funcionário.

`MarcacoesParaTratarApiTest.paginaAlemDoLimiteAntigo` cobre o limite anterior, o total e a ausência de duplicação. `incluidaPodeSerTratada` cobre inclusões desconsideradas na paginação. A reversão restaura a consulta anterior e a tela, sem alteração de dados ou migração.
