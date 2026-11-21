# Spec: Comprovante e arquivos fiscais assinados (REP-P)

- **Status**: Rascunho, **condicionada à P1** (REP-P formal ou uso gerencial)
- **Data**: 2026-11-20
- **ADRs relacionados**: ADR-0007 (assinatura e custódia do certificado), a criar
- **Risco**: **Alto** (valor legal, chave privada, contrato novo de API, dado pessoal)
- **Issues**: #31 a #34, #37, #41 (epic #43). Depende de [registro imutável](2026-11-rep-p-registro-imutavel.md).
- **Fonte das regras**: Portaria MTP 671/2021, arts. 79 a 91 e Anexo IX, lidos em portal não oficial. Os layouts oficiais do AFD e do AEJ estão no portal gov.br e **não foram lidos**; ACJEF não apareceu nos trechos lidos.

## Problema
O trabalhador não recebe prova da própria marcação, e o sistema não gera os arquivos que a fiscalização pede. Para ser REP-P, cada marcação precisa de comprovante, e o sistema precisa entregar AFD, AEJ e espelho de ponto assinados digitalmente.

## Quem usa e o que pode fazer
| Perfil | Pode |
|---|---|
| Funcionário | Obter o comprovante de cada marcação (sem pedir antes), extrair os das últimas 48 h, ver o próprio espelho mensal |
| RH | Gerar espelho e AEJ de qualquer funcionário |
| ADMIN | Gerar AFD de qualquer intervalo, gerir o certificado |
| Auditor-Fiscal | Perfil de consulta com autorização por objeto, acesso auditado (T6) |

## Regras de negócio
- **RN-01** Cada marcação tem comprovante com: cabeçalho "Comprovante de Registro de Ponto do Trabalhador", NSR, empregador, local do serviço (se atividade externa), trabalhador (nome e CPF), data e hora, nº de registro no INPI e hash SHA-256 da marcação.
- **RN-02** O comprovante é PDF assinado (PAdES, certificado ICP-Brasil), disponível logo após a marcação, sem pedido prévio; o empregado extrai os das últimas 48 horas.
- **RN-03** O AFD é gerado na hora, para qualquer intervalo, no layout oficial, com assinatura CAdES destacada (`.p7s`).
- **RN-04** O espelho de ponto mensal traz as marcações originais e as tratadas, e o trabalhador o acessa ao menos uma vez por mês.
- **RN-05** O AEJ é gerado no layout oficial e assinado como o AFD.
- **RN-06** O Auditor-Fiscal recebe os arquivos quando pedir, em até 2 dias; todo acesso fica na trilha.
- **RN-07** A chave privada do certificado nunca fica no repositório, em log ou na imagem; tem custódia em cofre de segredos, com rotação e alerta de expiração.
- **RN-08** O programa só é usado com o Atestado Técnico e Termo de Responsabilidade e com o registro no INPI (não é código: acompanhado na #37).

## Critérios de aceite
- **CA-01** (RN-01) Dado uma marcação, quando o comprovante é gerado, então traz todos os campos da RN-01 e o hash confere com o da marcação.
- **CA-02** (RN-02) Dado um comprovante, quando validado, então a assinatura PAdES é válida e cobre o conteúdo; alterado um byte, a validação falha.
- **CA-03** (RN-02) Dado um funcionário, quando bate o ponto, então o comprovante está disponível na resposta ou no link, sem outro pedido.
- **CA-04** (RN-02) Dado um funcionário, quando pede a lista de 48 h, então recebe só os dele; o de outro dá 403.
- **CA-05** (RN-03) Dado um intervalo, quando o AFD é gerado, então bate com o layout oficial e a assinatura `.p7s` valida.
- **CA-06** (RN-04, RN-05) Dado marcações originais e tratadas, quando o espelho e o AEJ saem, então mostram as duas e o total de horas coincide com o banco de horas.
- **CA-07** (RN-06) Dado o perfil de fiscalização, quando exporta, então o acesso fica registrado e outro perfil não alcança a rota.
- **CA-08** (RN-07) Dado a aplicação, quando o certificado está a menos de 30 dias de vencer, então emite alerta; a chave não aparece em log nem em imagem.

## Contrato e dados
- **API**: rotas novas, só crescem: comprovante por marcação, lista das últimas 48 h, espelho mensal, AFD e AEJ por intervalo. Nada existente muda.
- **Dados**: nenhum campo novo na marcação (vem da spec do registro); só metadados dos arquivos gerados, se for decidido guardá-los (P5).
- **Não muda**: o fluxo de marcar ponto.

## Fora de escopo
INPI e atestado (jurídico); validação oficial do layout por ferramenta externa, se não houver; marcação offline; ACJEF (não confirmado na portaria lida).

## Perguntas em aberto
| # | Pergunta | Dono | Resposta (data) |
|---|---|---|---|
| P1 | REP-P formal ou uso gerencial? Se for gerencial, esta spec vira opcional (só espelho gerencial) | Kaique, jurídico/RH | 2026-11-20: adiada; segue em Rascunho até o jurídico/RH responder P1, P2 e P3 |
| P2 | Quem detém o certificado ICP-Brasil: a empresa ou o desenvolvedor? (muda a custódia) | Kaique, jurídico | |
| P3 | Qual a versão vigente dos layouts de AFD e AEJ no portal gov.br? | Kaique | |
| P4 | Prazo de guarda dos arquivos gerados (liga com P3 da outra spec) | Jurídico | |
| P5 | Guardar os arquivos gerados ou regenerar sempre a partir do registro? *Premissa:* regenerar | Kaique | |

## Riscos e rollback
- **Problema**: assinatura inválida ou chave exposta tira o valor legal.
- **Solução**: assinatura com biblioteca consolidada (nada de criptografia própria), chave em cofre, ADR-0007.
- **Impactos**: dependência nova de assinatura PDF e CMS, a justificar com verificação de CVEs; rotas novas.
- **Riscos**: vazamento da chave, layout desatualizado, custo e prazo do certificado.
- **Como testar**: validar as assinaturas com verificador independente; teste de adulteração; teste de permissão por objeto.
- **Rollback**: as rotas novas saem sem afetar o registro.

## Tarefas
| # | Tarefa (um PR) | Critérios | Status | PR |
|---|---|---|---|---|
| T1 | ADR-0007: assinatura e custódia do certificado | RN-07 | A fazer | |
| T2 | Comprovante em PDF assinado | CA-01 a CA-04 | A fazer | |
| T3 | AFD por intervalo, assinado | CA-05 | A fazer | |
| T4 | Espelho de ponto mensal | CA-06 | A fazer | |
| T5 | AEJ assinado | CA-06 | A fazer | |
| T6 | Perfil de fiscalização e auditoria de acesso | CA-07 | A fazer | |
| T7 | Alertas de certificado | CA-08 | A fazer | |

## Rastreabilidade
Preencher a cada tarefa concluída (critério → teste, tarefa → PR).
