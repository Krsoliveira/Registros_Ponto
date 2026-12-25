# Spec: Registro de ponto imutável e identificável (núcleo do REP-P)

- **Status**: Aprovada em 2026-11-20 (Kaique), com as premissas P4, P5 e P7
- **Data**: 2026-11-20
- **ADRs relacionados**: ADR-0002 (modelo da ARP), a criar na T1
- **Risco**: **Alto** (migração de schema, dado pessoal, integridade com valor legal)
- **Issues**: #24 a #30, #35, #36, #38 (epic #43). Continua em [comprovante e arquivos fiscais](2026-11-rep-p-comprovante-e-arquivos-fiscais.md).
- **Fonte das regras**: Portaria MTP 671/2021, arts. 74 a 89 e Anexo IX, lidos em portal não oficial. Anexos I a VIII não foram lidos. Confirmar no DOU/gov.br e com o jurídico (P1, P6).

## Problema
Cada marcação é hoje uma linha mutável: a hora não tem fuso, não há número sequencial, nem hash, nem CPF, e nada impede `UPDATE` ou `DELETE` no banco. Com 30+ pessoas e vínculo trabalhista, a marcação precisa ser identificável, íntegra e imutável. Sem isso o registro não se sustenta numa fiscalização ou numa ação trabalhista.

## Quem usa e o que pode fazer
| Perfil | Pode |
|---|---|
| Funcionário | Registrar a própria marcação e consultar as próprias |
| RH (`FUNCIONARIO_CRUD`) | Cadastrar funcionários (inclui CPF) e **tratar** marcações (RN-08); nunca alterar a original |
| ADMIN | Tudo do RH, configurar empregador/estabelecimento, consultar a trilha (RN-06) |
| Usuário do banco da aplicação | Só `INSERT` e `SELECT` nas tabelas imutáveis (RN-05) |

## Regras de negócio
- **RN-01** Toda marcação recebe um **NSR** sequencial **por estabelecimento**, a partir de 1, sem lacunas nem repetição, mesmo com requisições simultâneas.
- **RN-02** Cada marcação guarda o instante da marcação e o instante da gravação, ambos **com fuso**.
- **RN-03** Cada marcação identifica o trabalhador (CPF e matrícula) e o estabelecimento (CNPJ/CPF do empregador).
- **RN-04** Cada marcação guarda um **hash SHA-256** calculado sobre NSR, CPF, instantes, tipo e o hash da marcação anterior do mesmo estabelecimento (encadeado: remover ou alterar uma quebra a cadeia).
- **RN-05** Marcação gravada não pode ser alterada nem apagada, nem pela API nem pelo usuário da aplicação no banco.
- **RN-06** Cadastro do empregador, inclusão/alteração/desativação de funcionário e ajuste de relógio entram numa **trilha imutável**: data/hora com fuso, tipo, responsável e CPF do afetado.
- **RN-07** O horário vem de relógio sincronizado com a Hora Legal Brasileira (variação máxima de 30 s). A aplicação mede o desvio e alerta ao passar do limite; **não** bloqueia a marcação.
- **RN-08** Correção é um **tratamento** separado (incluir ou desconsiderar uma marcação) com autor, data e motivo. A marcação original nunca muda.
- **RN-09** Não há restrição de horário para marcar, marcação automática nem exigência de autorização prévia de sobrejornada.
- **RN-10** A confirmação só volta ao trabalhador depois da gravação durável; se a gravação falhar, a resposta é erro, nunca sucesso.
- **RN-12** Marcação incompleta (entrada sem saída ou saída sem entrada, em dia anterior) é **sinalizada** ao trabalhador, ao RH e no resumo do período, nos últimos 30 dias, e **nunca bloqueia** a marcação seguinte (RN-09). O trecho incompleto continua fora do total de horas até ser tratado (RN-08); o resumo diz quais são em vez de omitir.
- **RN-13** *(passo de teste, provisório)* Com a chave `app.tratamento.inclusao-pelo-funcionario` ligada, o funcionário **inclui as marcações que esqueceu**, só as próprias, dos últimos 30 dias, **sem aprovação**, com **justificativa obrigatória** (10 a 500 caracteres). É um tratamento (RN-08): a original nunca muda; a inclusão fica em `tratamento_marcacao` (imutável), sempre identificada como "Incluída", com a justificativa à vista, e deixa um evento `INCLUSAO_DE_MARCACAO` na trilha, na mesma transação (sem trilha, não há inclusão). A sequência do dia precisa continuar coerente: a inclusão não cria nem agrava pendência (RN-12) e não repete marcação existente. **Não existe excluir nem alterar.** A chave vem desligada; só o staging a liga, até o jurídico decidir o rigor definitivo (P9).
- **RN-14** O expediente não passa das **23:30** (hora local do estabelecimento; decisão de 2026-11-24, #128). Não há turno que atravesse a meia-noite, então cada dia é analisado sozinho. Marcar depois das 23:30 é **aceito** (RN-09) e **sinalizado** (`aposLimiteDoDia`, selo "Após 23:30", aviso na confirmação); não muda o cálculo de horas. Quem esqueceu a saída usa a inclusão (RN-13).
- **RN-15** O sistema nunca fica sem administrador: desativar ou rebaixar o **último ADMIN ativo** é recusado (409), por qualquer rota e por qualquer pessoa, inclusive ele mesmo; duas requisições simultâneas são serializadas (linhas bloqueadas). O perfil de acesso se edita pela tela, com os mesmos limites do cadastro (só o ADMIN concede ADMIN e AUDITOR; quem tem só o cadastro não muda o próprio perfil).
- **RN-16** O cargo é **só o tipo** (Gerência, Liderança, Administrativo ou Operacional), sem título livre: no máximo um cargo por tipo (regra também no banco, V12). Só o administrador cria, troca o tipo, ativa, desativa e exclui; quem gerencia funcionários só lê a lista para escolher. Cargo desativado não é escolhido de novo, mas quem já o tem continua com ele. Excluir um cargo com funcionário vinculado é recusado (409); trocar para um tipo que já existe também. A API segue devolvendo `titulo` (sempre o nome do tipo) e ignora o `titulo` enviado.
- **RN-17** Uma sessão por usuário, em todos os perfis: cada login (e cada troca de senha) abre uma sessão nova e a anterior deixa de valer na próxima requisição dela, que recebe 401 com o motivo `SESSAO_SUBSTITUIDA` (a tela explica "você entrou em outro aparelho"). Sair encerra a sessão no servidor. O token vale 12 horas. Sem autenticação válida a resposta é 401 (`SESSAO_INVALIDA`); sem permissão segue 403.
- **RN-11** As marcações existentes migram preservadas: recebem NSR na ordem do tempo, hash encadeado calculado na migração e `origem = MIGRADA`; o CPF pode faltar só nelas.

## Critérios de aceite
- **CA-01** (RN-01) Dado um estabelecimento com NSR 41, quando duas marcações chegam juntas, então saem NSR 42 e 43, sem lacuna nem repetição (10 rodadas, banco real).
- **CA-02** (RN-01) Dado dois estabelecimentos, quando cada um recebe marcações, então cada um tem a sua sequência própria começando em 1.
- **CA-03** (RN-02) Dado uma marcação, quando consultada, então traz os dois instantes com fuso e o da gravação nunca é anterior ao da marcação.
- **CA-04** (RN-03) Dado um funcionário sem CPF válido, quando se tenta cadastrá-lo, então a resposta é 400; CPF repetido também é recusado.
- **CA-05** (RN-04) Dado uma cadeia de marcações, quando uma é adulterada ou removida direto no banco, então a verificação da cadeia aponta a primeira divergência.
- **CA-06** (RN-05) Dado o usuário do banco da aplicação, quando tenta `UPDATE` ou `DELETE` numa marcação, então o banco recusa.
- **CA-07** (RN-05) Dado qualquer perfil, quando chama a API para alterar ou apagar uma marcação, então não existe rota para isso (404/405).
- **CA-08** (RN-06) Dado um RH que desativa um funcionário, quando a operação conclui, então a trilha tem o evento com responsável e CPF do afetado, e ele não pode ser apagado.
- **CA-09** (RN-07) Dado um desvio de relógio acima de 30 s, quando medido, então um alerta é emitido e a marcação continua sendo aceita.
- **CA-10** (RN-08) Dado uma marcação errada, quando o RH a desconsidera com motivo, então a original continua intacta e o tratamento registra autor, data e motivo.
- **CA-11** (RN-08) Dado um funcionário comum, quando tenta tratar uma marcação, então recebe 403.
- **CA-12** (RN-10) Dado uma falha de gravação, quando o funcionário marca, então recebe erro e nenhuma confirmação.
- **CA-14** (RN-12) Dado um dia anterior com entrada sem saída (ou saída sem entrada), quando o funcionário consulta as pendências, então a lista traz o dia, a hora e o tipo; dia completo, o dia de hoje e dias além da janela de 30 dias não aparecem; o RH e o admin consultam as de outra pessoa e funcionário comum e auditor recebem 403.
- **CA-15** (RN-12) Dado uma pendência de ontem, quando o funcionário marca ponto hoje, então a marcação é aceita; e o resumo do período lista a pendência com o total de horas **igual ao de antes** (o trecho incompleto não conta).
- **CA-16** (RN-13) Dado uma saída esquecida de ontem, quando o funcionário a inclui com justificativa, então a pendência some, as horas e o banco de horas passam a contar o dia, a marcação aparece identificada como incluída e a original segue intacta.
- **CA-16b** (RN-13) Dado o dia atual sem nenhuma marcação, quando o funcionário inclui a entrada esquecida com horário anterior a agora e justificativa, então **200** e a inclusão aparece como “Incluída”. Hoje a entrada pode ficar em aberto, mas saída sem entrada e duas entradas (ou duas saídas) seguidas dão **400**, como nos dias passados.
- **CA-17** (RN-13) Dado justificativa vazia, curta ou longa demais, horário futuro, fora dos 30 dias, repetido, ou que deixaria a sequência incoerente, quando o funcionário tenta incluir, então recebe 400 e nada é gravado; com a chave desligada, 403.
- **CA-18** (RN-13) Dado uma inclusão, quando alguém tenta alterá-la ou apagá-la (API, papel da aplicação ou dono do banco), então não há rota (404/405) e o banco recusa.
- **CA-19** (RN-13) Dado uma inclusão, então há um evento na trilha com o autor; se o registro da trilha falhar, a inclusão inteira é desfeita; o auditor lista as inclusões com a justificativa; a justificativa nunca vai para o log.
- **CA-20** (RN-14) Dado uma marcação depois das 23:30 (hora local), quando o funcionário a consulta, então ela vem com `aposLimiteDoDia = true` e o selo "Após 23:30"; até as 23:30 em ponto, `false`; a marcação é aceita e o total de horas é o mesmo.
- **CA-21** (RN-12) Dado funcionários com marcação incompleta, quando o RH ou o admin abre "Marcações incompletas", então vê só quem tem pendência (ativo, em ordem de nome, paginado, com o total no cabeçalho) e o que falta; quem resolve com uma inclusão sai da lista; funcionário e auditor recebem 403. O funcionário também vê o aviso no banco de horas.
- **CA-22** (RN-15) Dado um único administrador ativo, quando ele tenta se desativar ou se rebaixar (PATCH ou PUT), então recebe 409 com a explicação e nada muda; com dois, um desativa o outro e o que sobra fica protegido; dois administradores se desativando ao mesmo tempo nunca zeram os ativos; o rebaixado perde o acesso administrativo na hora.
- **CA-23** (RN-16) Dado cargos antigos com título e funcionários vinculados, quando a V12 roda, então sobra um cargo genérico por tipo, cada funcionário passa para o genérico do seu tipo e nenhum se perde; o banco recusa um segundo cargo do mesmo tipo e um título que não seja o do tipo.
- **CA-24** (RN-16) Dado o administrador, quando cria, troca o tipo, ativa, desativa ou exclui um cargo, então funciona; tipo repetido e exclusão com funcionário vinculado dão 409 com explicação; RH lê a lista mas recebe 403 nas demais ações; funcionário e auditor recebem 403 em tudo.
- **CA-25** (RN-17) Dado o mesmo usuário em dois aparelhos, quando entra no segundo, então o primeiro recebe 401 `SESSAO_SUBSTITUIDA` na próxima ação e volta ao login com a explicação; vale para todos os perfis; Sair invalida o token no servidor; a troca de senha abre sessão nova; token sem sessão é recusado; o token vale 12 horas.
- **CA-13** (RN-11) Dado as marcações antigas, quando a migração roda, então NSR e hash são preenchidos na ordem do tempo, nenhuma é perdida e o rollback restaura o estado anterior.

## Contrato e dados
- **API**: só cresce, com **uma exceção aprovada** (P8): o cadastro de funcionário passa a exigir CPF. `/api/ponto/*` ganha `nsr` e os instantes com fuso; `horaMarcacao` e as demais chaves ficam como estão. Nenhuma rota de alteração ou exclusão de marcação é criada.
- **Tabelas novas**: `estabelecimentos` (empregador, CNPJ ou CPF, endereço; o contador de NSR entra na T4), `evento_arp` (trilha), `tratamento_marcacao`.
- **Colunas novas**: `funcionario.cpf`; em `registro_ponto`: `nsr`, `estabelecimento_id`, `cpf`, `instante_marcacao`, `instante_gravacao`, `hash`, `hash_anterior`, `origem`.
- **Migração** (Flyway, PostgreSQL, #16): expandir, migrar, contrair, cada passo em PR próprio. Backup antes; rollback = restaurar o backup.
- **Não muda**: as rotas e campos atuais, o login, as permissões existentes.

## Fora de escopo
Comprovante, AFD, AEJ, espelho e assinatura ICP-Brasil (outra spec); INPI e atestado técnico (jurídico); marcação offline; geolocalização e LGPD (#39); descarte por prazo de guarda (P3).

## Perguntas em aberto
| # | Pergunta | Dono | Resposta (data) |
|---|---|---|---|
| P1 | REP-P formal ou uso gerencial? (#42) Bloqueia a spec de comprovante e arquivos fiscais, não esta | Kaique, jurídico/RH | 2026-11-20: construir o núcleo agora; decisão do comprovante e arquivos assinados adiada até o jurídico/RH responder |
| P2 | Base legal para coletar o CPF e como protegê-lo | Jurídico | |
| P3 | Prazo mínimo de guarda dos registros | Jurídico | |
| P4 | Quantos estabelecimentos? *Premissa:* o modelo suporta vários; começa com um | Kaique | 2026-11-20: premissa aprovada |
| P5 | Quem pode tratar marcações? *Premissa:* ADMIN e RH, por permissão nova `TRATAR_MARCACAO` | Kaique | 2026-11-20: premissa aprovada |
| P6 | A sequência entrada, intervalo e saída conta como "restrição" do art. 74? Hoje recusa entrada em dobro | Jurídico | |
| P7 | CPF opcional só nas marcações migradas (RN-11)? *Premissa:* sim | Kaique, jurídico | 2026-11-20: premissa aprovada; jurídico confirma junto com P2 |
| P9 | Qual o rigor jurídico definitivo da inclusão (aprovação do RH, janela, limite por mês, assinatura do trabalhador, relatório de tratamentos)? *Premissa para o teste:* sem aprovação, 30 dias, só o próprio, justificativa obrigatória | Jurídico, Kaique | 2026-11-23: passo de teste decidido pelo Kaique; endurecer depois |
| P8 | Exigir CPF no `POST /api/funcionarios` quebra o contrato (a CA-04 manda recusar sem CPF). Obrigatório agora ou opcional até a `/api/v1`? | Kaique | 2026-11-20: **obrigatório agora, como exceção aprovada**. Único cliente é a tela do próprio sistema, atualizada no mesmo PR; sem produção nem `/api/v1` (#17) |

## Riscos e rollback
- **Problema**: registro sem valor legal e sem garantia de integridade.
- **Solução**: NSR sem lacuna por contador com linha bloqueada na mesma transação (sequence do banco deixa buraco ao reverter), hash encadeado, imutabilidade no banco, trilha. Detalhe no ADR-0002.
- **Impactos**: schema muda e o NSR serializa as marcações por estabelecimento. Combina com o bloqueio já feito em #51.
- **Riscos**: migração destrutiva dos legados, desempenho do contador, CPF é dado pessoal (nunca em log nem em teste com dado real).
- **Como testar**: critérios acima, contra PostgreSQL real, com teste paralelo para o NSR.
- **Rollback**: backup restaurado; migrações aditivas antes das contrações.

## Tarefas
| # | Tarefa (um PR) | Critérios | Status | PR |
|---|---|---|---|---|
| T1 | ADR-0002: modelo da ARP | todos | Feita (ADR aceito em 2026-11-20) | #61 |
| T2 | Flyway com baseline e `ddl-auto=validate` (#16) | pré-requisito | Em revisão | #62 |
| T3 | Estabelecimento e CPF do funcionário (API do estabelecimento só para ADMIN; tela do estabelecimento fica para a T4) | CA-04 | Em revisão | #71 |
| T4a | Expandir e gravar no formato novo: V3 aditiva, NSR por contador bloqueado, hash v1 encadeado, instantes com fuso, verificação da cadeia, `Clock` na zona de negócio; marcar exige CPF e estabelecimento | CA-01 a CA-03, CA-05, CA-12 | Em revisão | #72 |
| T4b | Migrar os legados: migração Java (V4) com cópia congelada do hash v1; recusa se faltar estabelecimento | CA-13 | Em revisão | #73 |
| T4c | Contrair: `NOT NULL`, `UNIQUE` do NSR, `CHECK` da hora local, CPF nulo só em `MIGRADA` (V5), só depois de backup com restauração conferida (ensaio em `docs/ensaios/`) | CA-03 | Em revisão | #75 |
| T4d | Telas: estabelecimentos (ADMIN), edição de funcionário (CPF e estabelecimento), vínculo em lote, lista de pendências, aviso antes de marcar com cadastro incompleto. API: `GET /api/estabelecimentos/opcoes`, `PATCH /api/funcionarios/estabelecimento`, `cadastroCompleto` em `tipos-disponiveis`; o documento do estabelecimento trava na primeira marcação | RN-03 | Em revisão | #76 |
| T5a | Imutabilidade no banco, camada do gatilho: V6 (`bloquear_alteracao`, gatilhos de UPDATE/DELETE e TRUNCATE) e `@Immutable` | CA-06 (gatilho) | Em revisão | #83 |
| T5b | Dois papéis de banco (dono e aplicação com só INSERT/SELECT, V7), guarda que recusa subir com papel indevido, 404/405 em vez de 500 para rota inexistente, testes de rota | CA-06 (papel), CA-07 | Em revisão | #84 |
| T6a | Base da trilha: `evento_arp` imutável (V9), `TrilhaServico.registrar` na mesma transação da operação, guarda estendida; primeiro tipo `CONSULTA_LOCALIZACAO` (#79) | RN-06 (base) | Em revisão | #88 |
| T6b | Eventos de cadastro, alteração e desativação de funcionário, do empregador e ajuste de relógio, e a consulta da trilha pelo ADMIN | CA-08 | A fazer | |
| T7a | Detectar e avisar marcação incompleta, sem bloquear e sem mudar o total (#127) | CA-14, CA-15 | Em revisão | |
| T7d | Tela do RH com as marcações incompletas da equipe e aviso no banco de horas (#127) | CA-21 | Em revisão | |
| T7e | Último administrador protegido e edição do perfil pela tela (#107, #124) | CA-22 | Em revisão | |
| T7f | Cargo por tipo, sem título, com CRUD do administrador (V12) | CA-23, CA-24 | Em revisão | |
| T7g | Sessão única por usuário, Sair no servidor e token de 12 h (V13) | CA-25 | Em revisão | |
| T7b | Incluir marcação esquecida pelo funcionário, com justificativa, sem aprovação, desligada por padrão (V11, ADR-0008) | CA-16 a CA-19 | Em revisão | |
| T7c | Limite das 23:30: aceitar e sinalizar a marcação depois dele (#128) | CA-20 | Em revisão | |
| T7 | Tratamento de marcações e revisão do art. 74 (ADR-0010, spec 2026-12-tratamento-de-marcacoes) | CA-10, CA-11 | Em andamento (#165) | |
| T8 | Hora Legal: medir o desvio e alertar | CA-09 | A fazer | |
| T9 | Backup e restauração testados | RN-10 | A fazer | |

## Rastreabilidade
Preencher a cada tarefa concluída (critério → teste, tarefa → PR).

| Tarefa | Teste |
|---|---|
| T2 | `SchemaFlywayTest` (migrações aplicadas e não editadas, `ddl-auto=validate`, índices) |
| CA-01 | `RegistroComNsrEHashTest.nsrConsecutivoComConcorrencia` (10 rodadas), `doisEstabelecimentosEmParalelo` |
| CA-02 | `RegistroComNsrEHashTest.sequenciasIndependentes` |
| CA-03 | `RegistroComNsrEHashTest.instantesComFuso`, `horaLocalEspelhaOInstante`; `RegistroPontoNsrEHashTest.instantesComFuso`, `gravacaoNuncaAntesDaMarcacao` |
| CA-05 | `RegistroComNsrEHashTest.cadeiaIntegra`, `marcacaoAlterada`, `cpfAlterado`, `marcacaoRemovida`, `ultimaMarcacaoRemovida`, `hashTrocado`; `HashMarcacaoTest` (vetores calculados em Python) |
| CA-12 | `RegistroComNsrEHashTest.falhaNaGravacaoNaoConsomeONsr`; `RegistroPontoNsrEHashTest.falhaNaGravacaoNaoConsomeONsr` |
| CA-14 | `AnaliseDeMarcacoesTest` (entrada sem saída, saída sem entrada, duas entradas seguidas, retorno de intervalo, hoje fora, vários dias, ordem); `PendenciasDeMarcacaoApiTest` (dia, hora e mensagem, dia completo, hoje, janela de 30 dias, só as próprias, RH/admin 200, funcionário e auditor 403); conferência no Chromium (início, Bater Ponto e relatório, desktop e celular) |
| CA-15 | `PendenciasDeMarcacaoApiTest.naoBloqueiaAMarcacaoDeHoje`, `resumoSinalizaENaoMudaOTotal` |
| CA-16 | `InclusaoDeMarcacaoApiTest.incluiAsaidaEsquecida`, `originalIntacta`, `incluiOIntervaloInteiro`, `paineisComInclusoes`; `BancoHorasServicoTest`, `RegistroPontoServicoTest` (as 449 suítes anteriores provam o resultado idêntico sem inclusões) |
| CA-17 | `InclusaoDeMarcacaoApiTest.justificativaObrigatoria`, `soNoPassado`, `janelaDeTrintaDias`, `sequenciaCoerente`, `semDuplicar`, `pedidoInvalido`, `quemNaoPodeIncluir`; `InclusaoDeMarcacaoDesligadaTest`; `ConfiguracaoPadraoTest` |
| CA-18 | `InclusaoDeMarcacaoApiTest.semRotaParaAlterarOuApagar`; `ImutabilidadeNoBancoTest.inclusaoImutavel`; `PapelDoBancoGuardaTest.updateNosTratamentos` |
| CA-19 | `InclusaoDeMarcacaoApiTest.deixaRastro`, `auditorVeAsInclusoes`, `justificativaForaDoLog`; `InclusaoSemTrilhaTest` |
| CA-16b | `InclusaoDeMarcacaoApiTest.inclusaoEntradaNoMesmoDia` e os três `hoje…` ao lado; `AnaliseDeMarcacoesTest` (dia em curso) |
| CA-20 | `LimiteDoDiaTest` (23:30 em ponto, 23:30:01, fim do dia, madrugada); `PendenciasDeMarcacaoApiTest.sinalizaDepoisDasVinteETresETrinta` |
| CA-21 | `PendenciasDaEquipeApiTest` (só quem tem pendência, perfis, inclusão tira da lista, desativado, paginação); conferência no Chromium (RH e admin, 1280 e 390 px, aviso no banco de horas) |
| CA-22 | `UltimoAdministradorApiTest` (único, dois administradores, rebaixar vale na hora, concorrência em 5 rodadas, não administrador); mutação: sem o bloqueio a concorrência falha, sem a conferência 3 testes falham; conferência no Chromium (editar perfil, recusa explicada, RH sem ADMIN/AUDITOR) |
| CA-23 | `MigracaoCargoPorTipoTest` (títulos viram genéricos, ninguém perde o vínculo, reaproveita o genérico, tabela vazia, o banco impõe a regra) |
| CA-24 | `CargoCrudApiTest` (lista, cadastrar, tipo repetido, tipo inválido, trocar o tipo, ativar e desativar, excluir, perfis, cargo desativado); mutações: sem a autorização do DELETE e sem a conferência de uso, 2 testes falham; conferência no Chromium |
| CA-25 | `SessaoUnicaTest` (último login derruba o anterior, todos os perfis, Sair, Sair sem sessão, Sair com senha provisória, troca de senha, token sem sessão, evento no log); `SessaoInvalidaTest`; `ConfiguracaoPadraoTest.tokenDeDozeHoras`; mutação: sem a conferência da sessão, 4 testes falham; conferência no Chromium com dois aparelhos |
| CA-13 | `MigracaoMarcacoesLegadasTest.numeraEEncadeia`, `preencheOsCampos`, `tabelaVazia`, `recusaSemEstabelecimento`, `recusaCadeiaJaIniciada`, `migradaConfereComHashMarcacao` (2500 marcações, atravessa os lotes); `HashCongeladoDaMigracaoTest` |
| CA-03 (banco) | `ContracaoDoRegistroTest` (sem NSR, NSR repetido, hora local incoerente, CPF só na migrada) |
| RN-03 (telas) | `TelasDeCadastroApiTest` (opções, aviso, lote tudo ou nada, limites, permissões, documento travado); conferência no Chromium com Playwright (estabelecimentos, pendências, lote, edição, aviso ao marcar) |
| CA-06 (gatilho) | `ImutabilidadeNoBancoTest` (UPDATE, DELETE e TRUNCATE recusados; INSERT e outras tabelas livres); os testes de adulteração da CA-05 passam a desligar o gatilho como dono, dentro da transação |
| CA-06 (papel) | `ImutabilidadeNoBancoTest` (a aplicação, com o papel restrito, não tem UPDATE, DELETE nem TRUNCATE); `PapelDoBancoGuardaTest` (a guarda recusa dono, superusuário e UPDATE concedido por engano) |
| CA-07 | `RotasDeMarcacaoTest` (PUT, PATCH e DELETE em seis caminhos, três perfis: 404/405); `GlobalExceptionHandlerTest` (405 e 404, não 500) |
| RN-06 (base) | `TrilhaDeEventosTest` (grava quem, quando, de quem; exige transação; volta junto se a operação falha; sem permissão para a aplicação; gatilho contra o dono; tipo inválido); `PapelDoBancoGuardaTest` (UPDATE concedido em `evento_arp` é recusado) |
| CA-04 | `CadastroComCpfTest.semCpf`, `cpfInvalido`, `cpfRepetido`, `corridaPorCpfRepetido`; `CpfTest`; `FuncionarioServicoTest` |
| T3 (LGPD) | `CadastroComCpfTest.cpfNaoVaiParaOLog`, `cadastroValido`, `listagemMascarada`; `EstabelecimentoApiTest` (só ADMIN) |
