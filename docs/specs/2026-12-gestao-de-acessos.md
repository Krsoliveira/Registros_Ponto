# Spec: Gestão de acessos na tela de funcionários

- **Status**: Implementada (aprovada em 20/12/2026)
- **Data**: 2026-12-20
- **Issue**: #230
- **Risco**: **Alto** (autorização, dado pessoal e contrato de API)

## Problema

Pela tela não dá para corrigir o nome de um funcionário nem desligar o acesso de quem saiu, embora a API permita. E as contas sem funcionário vinculado, como o administrador criado na instalação, não têm como ser listadas nem alteradas.

## Quem usa e o que pode fazer

| Perfil | Funcionários | Contas sem funcionário |
|---|---|---|
| Admin | Tudo | Ver, desativar, reativar, gerar senha provisória |
| RH (`FUNCIONARIO_CRUD`) | As regras de hoje (não mexe em Admin nem Auditor) | Nada: não recebe nem a lista |
| Auditor, Funcionário | Nada | Nada |

## Regras de negócio

- **RN-01** Só o ADMIN lista e altera contas sem funcionário.
- **RN-02** Ninguém desativa a própria conta nem gera senha para si por essa rota.
- **RN-03** O último administrador ativo não é desativado, nem em duas requisições simultâneas.
- **RN-04** A rota de contas não altera conta que tem funcionário.
- **RN-05** Desativar uma conta sem funcionário encerra a sessão: reativar não traz o token antigo de volta. Para funcionários segue a decisão da #50 (reativar devolve o acesso com o mesmo token); ver P1.
- **RN-06** A senha provisória é mostrada uma vez, exige troca no próximo acesso, encerra a sessão e o pedido "esqueci minha senha".
- **RN-07** Desativação e reativação vão para o log de segurança, só com os ids de quem sofreu e de quem fez.
- **RN-08** Na tela de funcionários: editar nome, turno e cargo (inclusive sem cargo), desativar e reativar com confirmação que diga o efeito, gerar senha provisória na linha, mostrar e filtrar inativos. Recusa do servidor aparece com a mensagem dele.

## Critérios de aceite

- **CA-01** (RN-01) A lista traz só contas sem funcionário, sem hash de senha; RH, funcionário e auditor recebem 403, sem login 401.
- **CA-02** (RN-02) Desativar a própria conta ou gerar senha para si dá 400.
- **CA-03** (RN-03) Dois administradores se desativando ao mesmo tempo: só um consegue.
- **CA-04** (RN-04) Conta de funcionário ou inexistente dá 400 e nada muda.
- **CA-05** (RN-05) Token antigo responde 401 depois de desativar e continua 401 depois de reativar.
- **CA-06** (RN-06) Com a senha gerada, o login pede a troca; o token anterior responde 401.
- **CA-07** (RN-08) Conferido no navegador, em desktop e celular.

## Contrato (só cresce)

| Método e rota | Resposta |
|---|---|
| `GET /api/funcionarios?ativo=true\|false` | filtro opcional; sem ele, todos (T2) |
| `GET /api/contas?pagina&tamanho` | `[{id, login, perfil, perfilLabel, ativo, propria}]`, total em `X-Total-Count` |
| `PATCH /api/contas/{id}/desativar` e `/ativar` | a conta |
| `POST /api/contas/{id}/senha-provisoria` | `{senhaProvisoria}` |

Sem migração.

## Fora de escopo

- Criar conta sem funcionário, renomear login ou mudar o perfil dela.
- Excluir pessoa ou conta: marcações e trilha precisam continuar apontando para elas.
- Registrar cadastro e desativação na **trilha imutável**: é a T6b da [spec do REP-P](2026-11-rep-p-registro-imutavel.md). Até lá, o rastro é o log de segurança.

## Perguntas em aberto

| # | Pergunta | Dono | Resposta (data) |
|---|---|---|---|
| P1 | Funcionário reativado deve precisar entrar de novo, como as contas sem funcionário? Hoje o token antigo volta a valer até vencer (#50) | Kaique | Fica como está por enquanto (20/12/2026) |

## Riscos e rollback

- **Ficar sem administrador:** coberto por RN-02 e RN-03.
- **Rollback:** reverter o commit. Uma conta desativada continua desativada; reative antes de voltar a versão.

## Tarefas

| # | Tarefa (um PR, base `develop`) | Critérios | Status | PR |
|---|---|---|---|---|
| T1 | Spec e API das contas sem funcionário | CA-01 a CA-06 | Entregue | #236 |
| T2 | Tela de funcionários: nome, turno, cargo, ativo, senha provisória (inclui #233) | CA-07 | Entregue | #237 |
| T3 | Tela: contas sem funcionário | CA-07 | Entregue | #238 |

## Rastreabilidade

| Critério | Teste (`ContaDeAcessoApiTest`) |
|---|---|
| CA-01 | `lista`, `soAdministrador` |
| CA-02 | `propriaConta` |
| CA-03 | `concorrencia` |
| CA-04 | `soContaSemFuncionario` |
| CA-05 | `desativarEReativar` |
| CA-06 | `senhaProvisoria` |
