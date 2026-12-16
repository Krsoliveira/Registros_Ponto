# Spec: Escalas do RH por estabelecimento (cadastro e trilha)

- **Status**: Implementada (issue #163)
- **Data**: 2026-12-16
- **Risco**: Alto (tabela nova e escrita na trilha imutável)

## Problema

A operação segue turnos de quatro horários definidos pelo RH, que variam de um estabelecimento para outro. Hoje cada horário é digitado a cada inclusão, o que gera erro e
não deixa rastro de qual turno valia. Este passo entrega **só o cadastro das escalas e a trilha de quem mexeu nelas**. Ele não
grava nenhuma marcação: a declaração de um período em escala é a #171 e depende deste passo.

## Quem usa e o que pode fazer

| Perfil | Pode |
|---|---|
| RH / Admin (`FUNCIONARIO_CRUD`) | Criar, alterar e desativar escalas, e listar as de qualquer estabelecimento |
| Auditor | Listar as de qualquer estabelecimento (403 ao gravar) |
| Funcionário | Listar só as do **próprio** estabelecimento (403 nas de outro); 403 ao gravar |
| Sem login | Nada (401) |

## Regras de negócio

- **RN-01** Uma escala tem nome (até 80 caracteres) e quatro horários: entrada, saída para o intervalo, retorno e saída final.
  Os horários seguem essa ordem estrita e **não cruzam a meia-noite**. A API valida e o banco também (`ck_escala_horarios_em_ordem`).
  Os horários são guardados em **minutos cheios**: segundos e frações enviados são descartados antes da validação (08:00:10 e
  08:00:50 viram o mesmo horário e a ordem estrita os recusa). O nome não aceita caracteres de controle (quebra de linha), porque
  vai para a trilha imutável.
- **RN-02** Toda escala pertence a **um estabelecimento ativo**, informado ao criar, e **não muda de estabelecimento** depois (o
  `estabelecimentoId` de uma alteração é ignorado). O nome é único entre as escalas **ativas do mesmo estabelecimento**, sem
  diferenciar maiúsculas (índice único parcial); o mesmo nome pode existir em outro estabelecimento, e o nome de uma escala
  desativada pode ser usado de novo.
- **RN-03** Desativar é lógico: a linha fica. Escala desativada não aparece na lista e não pode ser alterada nem desativada de novo.
- **RN-04** Criar, alterar e desativar gravam um evento imutável na trilha (`ESCALA_CRIADA`, `ESCALA_ATUALIZADA`,
  `ESCALA_DESATIVADA`) **na mesma transação**: sem rastro, a operação inteira é desfeita. O evento guarda quem fez e o nome e os
  horários (na alteração, o antes e o depois).
- **RN-05** A tabela `escala` é mutável (o RH edita), então não leva o gatilho de imutabilidade. O que é imutável é a trilha.
- **RN-06** O pedido recusado (validação) não deixa evento nem linha.
- **RN-07** Há no máximo **200 escalas ativas por estabelecimento** (a lista não é paginada; o volume esperado é de poucas
  dezenas). Acima disso a criação naquele estabelecimento dá 400 até alguém desativar uma; os outros seguem livres.
- **RN-08** Alterar e desativar bloqueiam a linha da escala (`PESSIMISTIC_WRITE`, prazo de 5 s): duas edições simultâneas se
  enfileiram, e o "antes" gravado na trilha é sempre o "depois" da edição anterior.
- **RN-09** Nome repetido na corrida (duas requisições ao mesmo tempo) é erro de negócio: o índice único barra a segunda e a API
  responde 400, nunca 500.
- **RN-10** (entregue na #173, PR separado, de que este depende) Corpo ilegível (JSON quebrado, horário `25:00` ou `abc`, corpo vazio) e id não numérico no caminho dão 400 com texto
  fixo, sem repetir o valor enviado. É o tratador global, que vale para toda a API.
- **RN-11** **Decisão (16/12/2026): escala por estabelecimento.** A lista exige o estabelecimento (`?estabelecimentoId=`): sem
  ele ou com um que não existe, 400. Quem tem `FUNCIONARIO_CRUD` e o auditor leem qualquer estabelecimento; o funcionário só o
  próprio (o estabelecimento do pedido não é confiável, então a checagem é no servidor).
- **RN-12** **Limite do modelo de acesso:** o sistema **não vincula usuário de RH a estabelecimento** (só o funcionário tem
  estabelecimento). Por isso quem tem `FUNCIONARIO_CRUD` **grava em qualquer estabelecimento**, e a trilha diz quem fez e em qual.
  Restringir o RH ao seu estabelecimento exige criar esse vínculo antes, e é uma funcionalidade à parte (não está neste passo).
- **RN-13** **Decisão (16/12/2026): o nome da escala vai para a trilha imutável.** É texto livre do RH; a orientação é não usar
  nome de pessoa. Isso não afirma conformidade legal.

## Critérios de aceite

| Id | Critério | Teste |
|---|---|---|
| CA-01 | O RH cria uma escala e ela aparece na lista das ativas com os horários gravados (RN-01) | `EscalaApiTest.rhCriaELista` |
| CA-02 | Funcionário e auditor não gravam (403); sem login, negado | `EscalaApiTest.soQuemGerenciaGrava` |
| CA-20 | A lista de um estabelecimento não traz as escalas de outro (RN-11) | `EscalaApiTest.listaSoDoEstabelecimentoPedido` |
| CA-21 | Funcionário lê só o próprio estabelecimento (403 no outro); auditor lê todos (RN-11) | `EscalaApiTest.leituraPorObjeto` |
| CA-22 | Sem estabelecimento, ou com um inexistente, a lista e o cadastro dão 400 (RN-11) | `EscalaApiTest.estabelecimentoObrigatorioEExistente` |
| CA-23 | Estabelecimento inativo não ganha escala nova (RN-02) | `EscalaApiTest.estabelecimentoInativoRecusado` |
| CA-24 | O mesmo nome pode existir em estabelecimentos diferentes (RN-02) | `EscalaApiTest.mesmoNomeEmOutroEstabelecimento` |
| CA-25 | A escala não muda de estabelecimento pela alteração (RN-02) | `EscalaApiTest.estabelecimentoNaoMuda` |
| CA-03 | Nome repetido entre ativas do mesmo estabelecimento é recusado, ignorando maiúsculas (RN-02) | `EscalaApiTest.nomeRepetidoRecusado` |
| CA-04 | O nome de uma escala desativada pode ser reutilizado (RN-02, RN-03) | `EscalaApiTest.nomeLiberadoAposDesativar` |
| CA-05 | Alterar para o nome de outra ativa é recusado; manter o próprio nome passa (RN-02) | `EscalaApiTest.alterarComNomeDeOutra` |
| CA-06 | Escala desativada ou inexistente não se altera nem se desativa (RN-03) | `EscalaApiTest.escalaForaDeUsoNaoSeMexe` |
| CA-07 | Horário fora de ordem, igual ou faltando é recusado e nada fica gravado (RN-01, RN-06) | `EscalaApiTest.horariosInvalidos`, `TrilhaDasEscalasTest.recusadoNaoDeixaEvento` |
| CA-08 | Nome vazio ou acima de 80 caracteres é recusado; com 80 passa (RN-01) | `EscalaApiTest.nomeComTamanhoInvalido` |
| CA-09 | O banco barra horário fora de ordem sem depender do serviço (RN-01) | `EscalaApiTest.bancoBarraHorarioForaDeOrdem` |
| CA-10 | Criar, alterar e desativar deixam um evento cada, com o autor e, na alteração, o antes e o depois (RN-04) | `TrilhaDasEscalasTest.umEventoPorOperacao` |
| CA-11 | Se a trilha falha, a escala não é criada, nem alterada, nem desativada (RN-04) | `EscalaSemTrilhaTest.trilhaFalhaDesfazAEscala`, `EscalaSemTrilhaTest.trilhaFalhaNaoMudaAEscalaExistente` |
| CA-12 | Alterar entre nomes de 80 caracteres cabe no detalhe da trilha (RN-04) | `EscalaApiTest.alteracaoComNomesNoLimiteCabeNaTrilha` |
| CA-13 | `id` e `ativa` vindos no corpo são ignorados (mass assignment) | `EscalaApiTest.camposDoServidorNaoVemDoCorpo` |
| CA-14 | Corpo ilegível ou parâmetro inválido dá 400 (RN-10) | `CorpoIlegivelApiTest` (#173) |
| CA-15 | Segundos são descartados; horários que colidem em minutos são recusados (RN-01) | `EscalaApiTest.horariosEmMinutosCheios` |
| CA-16 | Nome com quebra de linha é recusado; com `;` é gravado como veio (RN-01) | `EscalaApiTest.nomeSemCaractereDeControle` |
| CA-17 | No teto de 200 ativas do estabelecimento a criação é recusada, outro estabelecimento segue livre, e desativar uma libera vaga (RN-07) | `EscalaApiTest.tetoDeEscalasAtivasPorEstabelecimento` |
| CA-18 | Criações simultâneas com o mesmo nome: uma passa, as outras 400, nenhuma 500 (RN-09) | `EscalaConcorrenciaTest.mesmoNomeEmParalelo` |
| CA-19 | Edições simultâneas se enfileiram e a trilha encadeia antes e depois (RN-08) | `EscalaConcorrenciaTest.edicoesEmParaleloEncadeiam` |

## Contrato e dados

- `GET /api/escalas?estabelecimentoId=` (autenticado, com a regra da RN-11), `POST /api/escalas`, `PUT /api/escalas/{id}` e `PATCH /api/escalas/{id}/desativar`
  (só `FUNCIONARIO_CRUD`). Horários entram como `HH:mm` e saem como `HH:mm:ss` (ex.: `08:00:00`). Erro de negócio é 400; contrato só cresce.
- V18 cria `escala` com `estabelecimento_id` (chave estrangeira) e o índice único parcial por estabelecimento e nome. V19 só alarga o CHECK de tipo de `evento_arp` com os três eventos novos; nenhuma linha existente muda.

## Tela do RH (#179)

Item "Escalas" no painel, visível para quem tem `FUNCIONARIO_CRUD` (a permissão que vale é a do servidor). Escolhe o
estabelecimento, lista as escalas ativas, cria, edita e desativa (com confirmação). Na edição o estabelecimento fica travado
(RN-11). O campo do nome avisa que ele vai para a trilha imutável (RN-13). Não há reativação, porque a API não tem a operação.
Conferida à mão no Chromium em desktop e celular; **SEM TESTE** automatizado de navegador (#105).

## Fora de escopo

- Declarar um período em escala e gravar marcações a partir dela (#171).
- Escala que cruza a meia-noite (turno noturno): hoje recusada pela ordem estrita dos horários. Se a operação precisar, é decisão
  nova, com spec própria.
- Vincular escala a funcionário.
- Vincular o usuário de RH a um estabelecimento e restringir a gravação a ele (RN-12).

## Riscos e limites conhecidos

- **Rollback:** reverter o código. A V19 deixa o CHECK mais largo e os eventos já gravados não se apagam (a trilha é imutável); a
  tabela `escala` pode ficar ou sair com `DROP TABLE escala`, sem efeito sobre marcações, porque nada a referencia ainda.
- **Detalhe da trilha:** o campo tem teto de 500 caracteres. Com nome de 80 caracteres, o antes e o depois cabem com folga.
- **Nome com dado pessoal:** decidido que o nome vai para a trilha (RN-13). Se alguém digitar nome de pessoa, vira dado pessoal
  que não se corrige nem se apaga; a orientação é não usar. A tela da #171 deve escrever o nome com `textContent`, nunca como
  HTML.
- **Permissão:** gravar escala usa o recurso `FUNCIONARIO_CRUD`, o mesmo do cadastro de funcionário. Se o RH vier a ter perfis
  separados, será preciso uma permissão própria.
- **Corrida do teste de bloqueio:** a prova do RN-08 é probabilística (a falha sem o bloqueio apareceu nas três rodadas da
  mutação, mas não é uma prova formal).

## Rastreabilidade

Issue #163; PR deste passo na `develop`. A declaração de período é a #171.

## Tarefas

| # | Tarefa | PR |
|---|---|---|
| T1 | V18, V19, entidade, serviço, controlador e testes | #163 |
| T2 | Declaração de período em escala e bloqueio por funcionário | #171 |
| T3 | Tela do RH para cadastrar escalas | #179 |
