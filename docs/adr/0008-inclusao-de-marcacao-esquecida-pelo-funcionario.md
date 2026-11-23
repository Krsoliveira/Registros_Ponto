# ADR-0008 — Inclusão de marcação esquecida pelo funcionário, sem aprovação (passo de teste)

- **Status:** Provisória (2026-11-23). Vale só enquanto o sistema roda em staging; reavaliar antes de produção com dado real.
- **Decisão de:** Kaique. **Pendência jurídica:** P9 da spec (`docs/specs/2026-11-rep-p-registro-imutavel.md`).

## Contexto

O funcionário esquece de marcar (entrada, intervalo ou saída) e a marcação do dia seguinte não pode ser bloqueada
(RN-09). A deteção da marcação incompleta já existe (RN-12, #127), mas o trecho incompleto fica fora do total de
horas. Falta um caminho para completar o que foi esquecido. A marcação original é imutável (RN-05) e a correção é um
tratamento separado (RN-08).

## Alternativas

1. **Aprovação do RH antes de valer.** Mais forte juridicamente; exige tela, fila e regra de quem aprova. Adiada.
2. **O RH inclui no lugar do funcionário.** Concentra o trabalho e tira a autoria de quem esqueceu. Adiada.
3. **Funcionário inclui sozinho, com justificativa, sem aprovação (escolhida, para teste).** Entrega o fluxo inteiro
   (justificar, identificar, auditar) com o menor custo, e deixa o endurecimento como evolução.
4. **Permitir marcar em outro dia pela rota normal.** Descartada: misturaria marcação do REP com declarada e quebraria a
   cadeia de NSR e hash.

## Decisão

- Tabela `tratamento_marcacao` (V11), imutável (gatilho `bloquear_alteracao()` e `REVOKE`), **fora da cadeia de hash**: a
  inclusão é uma declaração, não uma marcação do REP, e aparece sempre como **"Incluída"**, com a justificativa.
- Regras: só o próprio funcionário; últimos 30 dias; passado; justificativa de 10 a 500 caracteres; sem repetir marcação;
  a sequência do dia não pode piorar (não cria nem agrava pendência). Só **incluir**: não há alterar nem excluir.
- Cada inclusão gera `INCLUSAO_DE_MARCACAO` na trilha (`evento_arp`) **na mesma transação**: sem trilha, não há inclusão.
  O texto da justificativa não entra na trilha nem no log; fica só na tabela.
- Horas, banco de horas, dashboard, resumo e pendências passam por `MarcacoesEfetivas` (originais mais inclusões). Sem
  nenhuma inclusão o resultado é idêntico ao anterior.
- A chave `app.tratamento.inclusao-pelo-funcionario` (`TRATAMENTO_INCLUSAO_PELO_FUNCIONARIO`) vem **desligada**; só o
  staging a liga. Com ela desligada a API recusa (403) e a tela não mostra o formulário.

## Consequências

- Quem usa de má-fé pode declarar horas que não trabalhou: o controle é a justificativa, a identificação e a trilha, não
  a prevenção. Por isso a chave fica desligada em produção até o jurídico decidir.
- A inclusão não tem valor de marcação do REP; o relatório e o auditor a distinguem da original.
- Evolução prevista (issue própria): aprovação do RH, limite por mês, relatório de tratamentos para o RH, turno noturno
  (#128), e a decisão jurídica da P9.
- **Rollback:** desligar a chave (as inclusões já gravadas continuam contando e visíveis, por serem imutáveis). Para
  desfazer de vez, só restaurando o backup anterior à V11; a migração é aditiva.
