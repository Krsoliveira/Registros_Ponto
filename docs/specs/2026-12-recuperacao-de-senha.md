# Spec: Esqueci minha senha (pedido ao RH, sem e-mail)

- **Status**: Implementada (issue #162)
- **Data**: 2026-12-15
- **Risco**: Alto (autenticação, endpoint público, tabela nova)

## Problema

Quem esquece a senha não tem canal próprio de pedido, e o RH não sabe quem precisa de ajuda. Decisão de produto: **sem e-mail** neste ciclo (o firewall de redes corporativas costuma bloquear ou atrasar o e-mail de recuperação); o RH atende pelo painel. Também acontece de a pessoa pedir e **lembrar a senha antes de o RH atender**: o pedido não pode ficar parado na fila, e a senha dela não pode ser trocada sem necessidade.

## Quem usa e o que pode fazer

| Perfil | Pode |
|---|---|
| Qualquer pessoa, sem login | Pedir ajuda informando o login (resposta sempre igual) |
| RH / Admin (`FUNCIONARIO_CRUD`) | Ver a fila, gerar senha provisória, dispensar o pedido |
| Funcionário e auditor | Nada na fila (403) |
| Admin | Também atende pedidos de administrador e auditor; o RH não |

## Regras de negócio

- **RN-01** `POST /api/auth/esqueci-senha` devolve **sempre o mesmo status e o mesmo texto**, exista o login ou não, esteja a conta ativa ou não.
- **RN-02** O pedido só entra na fila se a conta existe e está ativa. Um pedido **pendente por usuário**: pedir de novo ressalta o existente (o banco impõe com índice único parcial).
- **RN-03** O endpoint tem **limite próprio, só por IP** (cinco pedidos por hora, depois 429 com `Retry-After`), separado do limite de login: o login digitado não identifica ninguém, então não entra em balde compartilhado. Um IP esgotar o pedido não bloqueia outro IP nem o login dele, e falhas de login não bloqueiam o pedido. O IP é o do socket, nunca `X-Forwarded-For`. O login informado tem no máximo 100 caracteres; acima disso a resposta é a mesma e nada é consultado.
- **RN-04** O pedido sai da fila, sempre com o motivo registrado:
  - `SENHA_REDEFINIDA_PELO_RH`: o RH redefiniu ou gerou a senha (guarda quem atendeu);
  - `SENHA_TROCADA_PELO_USUARIO`: a pessoa trocou a própria senha;
  - **`LEMBROU_A_SENHA`: a pessoa entrou com a senha correta antes do RH atender. Nada é redefinido.** Senha errada não cancela;
  - `DISPENSADO_PELO_RH`: o RH descartou o pedido (a pessoa avisou que lembrou) sem alterar a senha.
- **RN-05** Pedir de novo depois de encerrado abre um pedido novo (o histórico fica na tabela).
- **RN-06** A fila mostra só o que quem consulta pode atender: o RH não vê nem dispensa pedido de administrador ou auditor (404, como se não existisse). A fila tem teto de 100 pedidos, do mais recente ao mais antigo.
- **RN-08** O encerramento do pedido por login é efeito secundário: se falhar, a pessoa entra do mesmo jeito, o pedido fica pendente e o evento `ESQUECI_SENHA_NAO_ENCERRADO` é registrado. Abrir/ressaltar e encerrar são comandos atômicos no banco: dois pedidos simultâneos dão 200 e um só pendente, e só o primeiro encerramento vale.
- **RN-07** A senha provisória é gerada no servidor (`POST /api/funcionarios/{id}/senha-provisoria`), devolvida **uma vez** e nunca registrada em log; a pessoa precisa trocá-la no primeiro acesso. O painel pede confirmação e lembra de conferir quem é a pessoa fora do sistema. Toda definição de senha pelo RH registra o evento `SENHA_DEFINIDA_PELO_RH` (ids do alvo e de quem agiu). A tabela guarda só ids e datas.

## Critérios de aceite

- **CA-01** (RN-01) Dado login existente e login inexistente, quando pedem ajuda, então status e corpo são idênticos.
- **CA-02** (RN-02) Dado dois pedidos seguidos do mesmo usuário, então há um só pedido pendente; conta desativada ou inexistente não cria pedido.
- **CA-03** (RN-03) Dado o sexto pedido do mesmo IP, então **429** com `Retry-After`; outro IP e o login do IP bloqueado seguem em 200, e 25 falhas de login do IP não bloqueiam o pedido.
- **CA-04** (RN-04) Dado um pedido pendente, quando a pessoa entra com a senha correta, então o pedido encerra como `LEMBROU_A_SENHA`, ninguém aparece como atendente e o hash da senha não muda; com a senha errada, o pedido continua pendente.
- **CA-05** (RN-04) Dado um pedido pendente, quando o RH redefine ou gera a senha, então o pedido encerra com o RH como autor; quando a pessoa troca a própria senha, encerra como `SENHA_TROCADA_PELO_USUARIO`.
- **CA-06** (RN-04) Dado um pedido pendente, quando o RH dispensa, então **204**, o pedido encerra e a senha não muda; dispensar de novo dá **404**.
- **CA-07** (RN-06) Dado funcionário ou auditor, quando lista ou dispensa, então **403**; dado pedido de administrador, o RH não o vê e recebe 404 ao dispensar, e o administrador vê e dispensa.
- **CA-08** (RN-07) Dado o RH gerando a senha provisória, então a pessoa entra com ela, `precisaTrocarSenha` é verdadeiro e a senha antiga deixa de valer; funcionário e auditor recebem 403 e o RH não gera a de um administrador.
- **CA-10** (RN-08) Dado dois pedidos simultâneos do mesmo login, então 200 nos dois e um só pendente; dado falha ao encerrar o pedido, o login devolve 200 (`AuthControladorPedidoDeSenhaTest`).
- **CA-09** (banco) A V17 recusa dois pendentes do mesmo usuário, encerramento pela metade e motivo desconhecido.

## Contrato e dados

- API nova (só cresce): `POST /api/auth/esqueci-senha`, `GET /api/recuperacao-senha/pendentes`, `POST /api/recuperacao-senha/{id}/dispensar`, `POST /api/funcionarios/{id}/senha-provisoria`.
- Migração `V17__solicitacao_recuperacao_senha.sql`: tabela mutável (o pedido é encerrado depois), por isso **sem** o gatilho de imutabilidade; só ids e datas, sem dado pessoal. Os privilégios vêm do padrão da V7.
- Eventos de segurança `ESQUECI_SENHA_SOLICITADO` e `ESQUECI_SENHA_ENCERRADO` (com o motivo), só com o id do usuário.

## Fora de escopo

- E-mail transacional, link assinado e token de uso único (reavaliar com a política de e-mail e domínio).
- Aviso ativo ao RH (e-mail, push): hoje o RH vê a fila no painel.
- Redefinição pela própria pessoa sem o RH.

## Riscos e limites conhecidos

- **Enumeração por tempo:** a busca no banco só acontece para login informado; a diferença de tempo é mínima. Aceito nesta versão por haver limite por IP e nenhuma confirmação na resposta.
- **Spam da fila:** quem pede em nome de outra pessoa só consegue deixar um pedido pendente por conta; ele some quando a dona entra. Limite por IP contém o volume.
- **Engenharia social:** o pedido é anônimo; por isso o RH confirma a identidade fora do sistema antes de entregar a senha. Se o RH precisa de um fator extra é decisão do RH, não da spec.
- **Pedido apagado por quem tem a senha:** quem já tem a senha de uma conta (vazada) a usa para entrar e o pedido do dono real some como `LEMBROU_A_SENHA`. O motivo fica na tabela e no log; não há alerta. Risco residual aceito.
- **Fila com mais de 100 pedidos:** só os 100 mais recentes aparecem; com a equipe atual não ocorre.
- **Retenção:** as linhas encerradas ficam na tabela (só ids e datas). O prazo é decisão humana (jurídico).
- **Memória:** o limite de IP é em memória, por instância (como o de login); com mais de uma instância o teto é por instância.

## Rastreabilidade

| Critério | Teste |
|---|---|
| CA-01 a CA-08 | `EsqueciSenhaApiTest`; limites em `ControleDeTentativasEmMemoriaTest` |
| CA-10 | `EsqueciSenhaApiTest` (simultâneos) e `AuthControladorPedidoDeSenhaTest` |
| CA-09 | `RecuperacaoDeSenhaBancoTest` |

## Tarefas

| # | Tarefa | Critérios | Status | PR |
|---|---|---|---|---|
| T1 | V17, entidade, serviço, endpoints e encerramento automático | CA-01 a CA-09 | Feito | issue #162 |
| T2 | Tela pública, link no login e painel do RH | CA-04, CA-06 | Feito | issue #162 |
