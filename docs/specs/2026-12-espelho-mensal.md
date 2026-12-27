# Spec: Espelho de ponto mensal em PDF

- **Status**: Implementada (20/12/2026)
- **Data**: 2026-12-20
- **Issue**: #231
- **ADRs**: [0014](../adr/0014-pdfbox-para-gerar-pdf.md)
- **Risco**: **Alto** (dado pessoal, autorização, contrato de API e dependência nova)

## Problema

O período só pode ser consultado na tela. Não há como entregar, arquivar ou conferir o mês de uma pessoa num documento.

O documento segue o conteúdo do art. 84 da Portaria MTP 671/2021 até onde o sistema tem os dados, mas **não afirma conformidade**: o espelho e o AEJ formais são da #33.

## Quem usa e o que pode fazer

| Perfil | Pode |
|---|---|
| Quem tem `FUNCIONARIO_CRUD` (Admin e, se concedido, RH) | Baixar o espelho de qualquer funcionário |
| Funcionário e RH sem a permissão | Baixar só o próprio |
| Auditor | Baixar o espelho da matrícula informada. O PDF continua sem coordenada. |

A tela de relatório só deixa o Admin consultar outra pessoa. No espelho vale a permissão de cadastro, como pede a issue.

## Regras de negócio

- **RN-01** O espelho é de um mês (`AAAA-MM`) e de um funcionário. Mês futuro é recusado.
- **RN-02** Cabeçalho: empregador (nome e documento do estabelecimento), trabalhador (nome, matrícula, CPF completo, cargo e primeiro dia de trabalho), mês, data de emissão, turno, carga semanal e, se houver, o padrão em ciclo. Dado que falta aparece como "não informado".
- **RN-03** Identificação e jornada contratual são as do cadastro no momento da emissão; mudança no meio do mês não é historiada no cabeçalho.
- **RN-04** Cada dia do mês mostra as marcações originais, as incluídas e as desconsideradas, identificadas como tal, a desconsiderada com o motivo. Desconsiderada não entra em total.
- **RN-05** Cada dia mostra as horas trabalhadas e as esperadas; dia com marcação sem par e feriado são avisados.
- **RN-06** Totais do mês: trabalhado, esperado, diferença e compensado, pelo mesmo cálculo do banco de horas.
- **RN-07** Saldo acumulado até o fim do mês: trabalhado menos esperado menos compensações, desde o primeiro ponto. No mês corrente ele é igual ao saldo do banco de horas e, como lá, desconta também as compensações de data futura; nos meses passados, só as datadas até o fim do mês. Sem nenhum ponto registrado, os totais são zero.
- **RN-08** Antes do primeiro ponto registrado não há esperado, como no banco de horas.
- **RN-09** O mês corrente sai marcado como parcial, calculado até o momento da emissão.
- **RN-10** O documento diz que não é assinado digitalmente.
- **RN-11** Não leva coordenada nem nome do local. O CPF aparece só dentro do PDF: nunca em log, nome de arquivo, URL ou mensagem de erro.
- **RN-12** A permissão é conferida antes de procurar o funcionário: quem não pode recebe 403, exista a matrícula ou não. O auditor pode pedir qualquer matrícula; sem matrícula, a resposta é 400.
- **RN-13** Cada emissão vai para o log de segurança, com os ids de quem baixou e do funcionário, e o mês.

## Critérios de aceite

- **CA-01** (RN-02, RN-10) O PDF traz o cabeçalho completo e o aviso de não assinado; sem CPF, cargo ou estabelecimento, sai "não informado".
- **CA-02** (RN-04, RN-05) Um mês com marcação original, incluída, desconsiderada e sem par mostra cada uma identificada; a desconsiderada não soma.
- **CA-03** (RN-06, RN-07) No mês corrente, com jornada em ciclo, feriado e compensação, o saldo acumulado é igual ao do banco de horas.
- **CA-04** (RN-06, RN-08) Mês passado: os totais contam só os dias dele; mês anterior ao primeiro ponto sai zerado.
- **CA-05** (RN-01) Mês futuro ou mal formado dá 400.
- **CA-06** (RN-12) Funcionário pedindo a matrícula de outro (existente ou não) recebe 403; sem login, 401; quem tem a permissão ou o perfil de auditor e informa matrícula inexistente recebe 400. O auditor sem matrícula recebe 400.
- **CA-07** (RN-11) O PDF não tem coordenada nem local; o nome do arquivo é `espelho-<matrícula>-AAAA-MM.pdf`, só com letras, números, `-` e `_`; a resposta não é armazenada em cache.
- **CA-08** (RN-04) Caractere que a fonte não representa (emoji no motivo ou no nome) vira `?` e o PDF é gerado.
- **CA-09** (RN-13) O log da emissão não tem CPF nem nome.
- **CA-10** Conferido no navegador, em desktop e celular, e o PDF conferido visualmente.

## Contrato (só cresce)

| Método e rota | Resposta |
|---|---|
| `GET /api/espelho?mes=AAAA-MM&matricula=` | `application/pdf` como anexo, `Cache-Control: no-store` |

`matricula` é opcional para quem não é auditor: sem ela, o próprio funcionário; conta sem funcionário precisa informar (400). O auditor informa a matrícula. Sem migração.

## Fora de escopo

- Assinatura digital (#34), AEJ e AFD (#32, #33).
- Data de admissão (#240): o documento mostra o primeiro dia de trabalho, com esse nome.
- Hora noturna reduzida (#241).
- Marcação pré-assinalada: o sistema não tem.
- CSV ou Excel, exportação em lote e envio por e-mail.

## Perguntas em aberto

| # | Pergunta | Dono | Resposta (data) |
|---|---|---|---|
| P1 | Só PDF, ou também CSV/Excel? | Kaique | Só PDF (20/12/2026) |
| P2 | CPF completo no PDF, como pede o art. 84, apesar de a #231 falar em não usar o CPF completo? | Kaique | Sim, só dentro do PDF (20/12/2026) |
| P3 | O auditor baixa o espelho? | Kaique | Não na #231 (20/12/2026). No residual gerencial da #41, o auditor baixa o PDF, com matrícula, sem assinatura e sem AFD/AEJ. |

## Riscos e rollback

- **Problema**: entregar o documento de um mês sem abrir caminho para ler o de outra pessoa.
- **Solução**: permissão antes da busca (RN-12), testes de abuso com mutação.
- **Impactos**: uma rota, uma dependência, um botão na tela de relatório.
- **Riscos**: o arquivo baixado leva o CPF e, se repassado, sai do controle do sistema; total diferente do banco de horas (CA-03); dependência com falha conhecida (Dependency-Check e Trivy).
- **Como testar**: extrair o texto do PDF nos testes; comparar com o banco de horas; abrir o arquivo.
- **Rollback**: reverter os commits; não há dado novo no banco.

## Tarefas

| # | Tarefa (um PR, base `develop`) | Critérios | Status | PR |
|---|---|---|---|---|
| T1 | Spec e ADR-0014 | | Entregue | #242 |
| T2 | Dados do mês, sem PDF | CA-02 a CA-04 | Entregue | #243 |
| T3a | Gerador do PDF | CA-01, CA-08 | Entregue | #245 |
| T3b | Rota e autorização | CA-05 a CA-07, CA-09 | Entregue | #246 |
| T4 | Botão "Baixar espelho" na tela de relatório | CA-10 | Entregue | #247 |

## Rastreabilidade

| Critério | Teste (`EspelhoMensalTest`) |
|---|---|
| CA-02 | `marcacoesDoDia` |
| CA-03 | `saldoIgualAoDoBanco` |
| CA-04 | `mesPassado` |
| CA-05 | `recusas`; `EspelhoApiTest.mesInvalido` |
| CA-06 | `EspelhoApiTest.deOutraPessoa`, `auditor`, `comPermissao` |
| CA-07 | `EspelhoApiTest.proprio` |
| CA-09 | `EspelhoApiTest.log` |
| CA-01 | `EspelhoPdfTest.cabecalho`, `semDados` |
| CA-08 | `EspelhoPdfTest.caracteresEPaginas` |
| CA-10 | Sem teste automático: conferido no Chromium a 1280 e 390 px (funcionário, RH, admin e auditor); PDF conferido visualmente na T3 |
