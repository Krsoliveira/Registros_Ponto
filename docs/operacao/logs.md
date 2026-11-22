# Logs e saúde da aplicação

Cobre o log técnico (o que a aplicação escreve no console) e as sondas de saúde. A **trilha de auditoria** (`evento_arp`) é outra coisa: fica no banco, é imutável e prova quem consultou o quê (ver [ADR-0002](../adr/0002-modelo-da-arp.md)). O log técnico serve para diagnosticar incidente e abuso e pode ser rotacionado.

## Formato

| Ambiente | Formato |
|---|---|
| Produção (sem perfil) | Uma linha JSON por evento em stdout (`logging.structured.format.console=logstash`) |
| `dev` (`./mvnw spring-boot:run`) | Texto legível, com o id da requisição entre colchetes |

Campos principais do JSON: `@timestamp`, `level`, `message`, `logger_name`, `thread_name`, `requestId` e, conforme o evento, `evento`, `metodo`, `caminho`, `status`, `duracaoMs`, `escopo`, `ip`, `usuarioId`. Exceções saem com a pilha em `stack_trace`.

## Identificador de requisição

Toda resposta (inclusive 401, 403, 404, 429 e 5xx) traz o cabeçalho `X-Request-Id`. O mesmo valor está em **todas** as linhas de log escritas durante aquela requisição (`requestId`). Quem reportar um erro informa o id e o log certo aparece: filtre por `requestId`.

O id é sempre gerado pelo servidor. Um valor enviado pelo cliente é ignorado (forjaria linhas de log).

## Eventos

Uma linha de acesso por chamada à API (`requisicao <método> <caminho> -> <status> (<n> ms)`), sem a query string. Estáticos e sondas de saúde não entram.

| `evento` | Nível | Quando | Campos |
|---|---|---|---|
| `LOGIN_FALHOU` | WARN | Credenciais recusadas (mesma linha para conta inexistente, senha errada ou conta desativada) | só o `requestId` |
| `LOGIN_BLOQUEADO` | WARN | Um limite de falhas estourou | `escopo` (`ip`, `conta-e-ip`, `conta`), `ip` |
| `SENHA_PROVISORIA_BARROU_ACESSO` | INFO | Token válido de conta com senha provisória tentou outra rota da API | `usuarioId` |
| `ACESSO_NEGADO` | WARN | `AccessDeniedException` na regra de negócio | `usuarioId` (nulo se anônimo) |

Erros inesperados (5xx) saem em ERROR com a pilha; o cliente recebe só a mensagem genérica.

## Log do proxy (Nginx)

O proxy (`deploy/proxy/`) escreve uma linha JSON por requisição em stdout, com `@timestamp`, `level`, `logger_name` (`nginx`), `metodo`, `caminho` (sem a query), `status`, `duracaoS`, `ip`, `requestId` (o `X-Request-Id` devolvido pela aplicação, vazio quando o proxy responde sozinho: 404 do `/actuator`, 413, 429) e `idProxy`. Para seguir uma requisição de ponta a ponta, filtre o `requestId` no proxy e na aplicação. Nunca registra `Authorization` nem corpo.

## O que nunca entra no log

Senha (digitada ou provisória), token, CPF, login digitado, coordenada, corpo de requisição e query string. O IP só aparece nos bloqueios de login (decisão da #19). Isto é vigiado por teste (`LogsSemDadoPessoalTest`): ele roda os fluxos que tocam esses dados, captura o log e falha se qualquer um aparecer.

Regra para código novo: logue o **id numérico** do usuário, nunca o login nem o CPF; contexto suficiente para reproduzir, sem o dado pessoal.

## Níveis

- **ERROR**: erro de sistema inesperado (banco fora, bug). Sempre com a pilha.
- **WARN**: recusa de segurança ou configuração arriscada, esperada mas que merece atenção (login falho, bloqueio, acesso negado, papel de banco com privilégio demais).
- **INFO**: linha de acesso e fatos do ciclo de vida (subida, criação do admin).
- **DEBUG**: detalhe de diagnóstico, desligado por padrão.

Erro de negócio previsível (validação, 404 de regra) não é ERROR: trata-se e responde-se.

## Saúde

| Sonda | Caminho | Uso |
|---|---|---|
| Liveness | `/actuator/health/liveness` | o processo está vivo (reiniciar se falhar) |
| Readiness | `/actuator/health/readiness` | pronto para tráfego: confere o banco; 503 enquanto o banco estiver fora |

Abertas sem autenticação e só com `{"status":"UP"}`: sem componentes, versões ou detalhes. Nenhum outro endpoint do Actuator é exposto (`/actuator/env`, `/actuator/heapdump` etc. respondem 404). No deploy (#95) o healthcheck da plataforma usa o readiness.

## Como ler em produção

No Railway, os logs do serviço mostram o JSON; busque por `requestId:<id>` ou `evento:LOGIN_BLOQUEADO`. A retenção é a do plano da plataforma e não substitui a trilha `evento_arp`, que é o registro de auditoria.

## Fora de escopo (ainda)

Alertas e painéis de métricas (avaliar depois do primeiro deploy), propagação do id para chamadas externas (não há nenhuma) e o id no corpo do erro (vem com o Problem Details da #17).
