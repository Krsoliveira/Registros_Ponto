# ADR-0010 — Desconsideração de marcação pelo RH, sem apagar a original

- **Status:** Provisória (2026-12-17). Chave desligada em todos os ambientes.
- **Data:** 2026-12-02; adaptada a este projeto em 2026-12-17
- **Decisão de:** Kaique. **Pendência jurídica:** P6 e P9 da spec do registro imutável (`docs/specs/2026-11-rep-p-registro-imutavel.md`).
- **Spec:** [`2026-12-tratamento-de-marcacoes.md`](../specs/2026-12-tratamento-de-marcacoes.md)

## Contexto

Uma marcação errada (por exemplo, o tipo errado às 07:10) não tem correção: fica gravada e entra no cálculo de horas,
e nem o RH a corrige. A spec do registro imutável prevê o tratamento (RN-08, CA-10, CA-11) e a permissão
`TRATAR_MARCACAO` (premissa P5: ADMIN e RH), ainda não implementados. A inclusão (ADR-0008) só acrescenta marcações;
não resolve a marcação errada, que continua somando. A marcação original é imutável e fica na cadeia de NSR e hash
(ADR-0002).

## Alternativas

1. **Alterar ou apagar a marcação original.** Descartada: quebra a imutabilidade, o NSR e a cadeia de hash (ADR-0002).
2. **Só incluir a marcação certa, sem tirar a errada.** Descartada: a errada continua no cálculo, e o dia fica com
   marcações a mais ou sem par.
3. **O funcionário pede a correção e o RH aprova.** Adiada para uma segunda fase: exige fila e tela de aprovação.
4. **Desconsiderar sozinho como fluxo principal.** Descartada como principal: pode deixar o dia incompleto. Fica
   aceito só quando não piora o dia.
5. **Desconsiderar a errada e incluir a certa na mesma operação, tudo ou nada (escolhida).** Cobre erro de tipo e de
   horário (o substituir troca os dois), com a original preservada e a correção auditável.
6. **Permitir desfazer a desconsideração.** Descartada: a tabela é imutável; corrigir uma desconsideração é incluir a
   marcação de novo.

## Decisão

- Tabela nova `desconsideracao_marcacao` (V20, aditiva), **imutável**: gatilho `bloquear_alteracao()` e `REVOKE` de
  UPDATE, DELETE e TRUNCATE do papel `registro_ponto_app`; entra em `PapelDoBancoGuarda.TABELAS_IMUTAVEIS`. Cada linha
  aponta para uma marcação original (`registro_ponto_id`) **ou** para uma inclusão (`tratamento_id`), nunca as duas, e
  há no máximo uma desconsideração por alvo. Guarda motivo (10 a 500 caracteres), instante gravado pelo servidor, o
  usuário e a cópia do login do autor.
- A V20 também amplia o CHECK de tipo de `evento_arp` (`MARCACAO_DESCONSIDERADA`) e o de recurso de
  `permissoes_perfil` (`TRATAR_MARCACAO`). ADMIN e RH recebem a permissão por padrão; o auditor nunca.
- A marcação original **não muda** e continua na cadeia de hash.
- Todo cálculo passa por `MarcacoesEfetivas`, que passa a excluir as desconsideradas. Histórico, auditoria e a consulta
  do painel de pontos abertos são ajustados à parte. A marcação desconsiderada aparece **riscada, com o motivo**, no
  histórico, no relatório e na auditoria; nunca some.
- Só ADMIN e RH com `TRATAR_MARCACAO`; ninguém trata as próprias marcações. A permissão **não pode ser concedida**
  aos perfis funcionário e auditor: o serviço de permissões recusa e o banco tem um CHECK.
- O funcionário não desfaz o tratamento: no dia com marcação desconsiderada, ele não inclui nem declara. O RH pode
  incluir, inclusive sem desconsiderar. (Bloquear só o mesmo minuto foi descartado: bastava incluir um minuto depois.)
- Cada pedido do RH tem um `pedido_id`, gravado nas desconsiderações e nas inclusões: liga a marcação desconsiderada à
  que a substituiu. Entra já na V20 porque as tabelas são imutáveis e não há como preencher depois.
- Quem trata é sempre uma pessoa do quadro: a conta sem funcionário vinculado (como o `admin` inicial) não
  desconsidera marcação, para a trilha identificar quem foi. O RH ou o admin que for tratar precisa de uma conta com funcionário.
- Só o ADMIN cria, promove, rebaixa ou redefine a senha de uma conta RH, que nasce com `TRATAR_MARCACAO` (#196).
- Janela de 30 dias (`JanelaDeTratamento.DIAS`, a mesma da inclusão), para o alvo e para as novas inclusões.
- A operação não pode piorar nenhum dia afetado; o pedido de um funcionário é atendido por vez (bloqueio pessimista).
- Trilha: `MARCACAO_DESCONSIDERADA` por alvo e `INCLUSAO_DE_MARCACAO` por inclusão (autor = quem trata), na mesma
  transação; sem trilha, nada é gravado. O motivo fica só na tabela, nunca no log nem na trilha.
- A chave `app.tratamento.desconsideracao-pelo-rh` (`TRATAMENTO_DESCONSIDERACAO_PELO_RH`) vem **desligada**. Desligada,
  criar tratamento dá 403; as desconsiderações já gravadas continuam valendo.

## Consequências

- O RH pode mudar horas e saldos de banco de horas **retroativamente** (dentro de 30 dias), sem desfazer. Os controles
  são a permissão própria, o motivo obrigatório, a trilha, a janela e a chave desligada em produção.
- A desconsideração não apaga prova: a original segue na cadeia e visível, riscada.
- Se o jurídico não aceitar a desconsideração como tratamento (art. 74), a funcionalidade fica desligada; nada precisa
  ser desfeito no banco.
- Evolução prevista: o funcionário pedir a correção, com aprovação do RH (fora desta versão); relatório de tratamentos.
- **Rollback:**
  - Desligar a chave impede novas desconsiderações; as existentes continuam valendo (são imutáveis).
  - Reverter só o código com desconsiderações já gravadas faria a versão antiga contar de novo as marcações erradas e
    mudaria saldos: nesse caso, manter o filtro de leitura ou restaurar o backup anterior à V20.
  - A V20 é aditiva e pode ficar, mas **antes de publicar uma versão anterior a ela** é preciso rodar no banco:
    `UPDATE permissoes_perfil SET permitido = false WHERE recurso = 'TRATAR_MARCACAO';`. A versão antiga não conhece
    esse valor e responde 500 em `/api/permissoes/minhas` para o RH enquanto a linha estiver permitida. As linhas
    ficam: ao voltar para a versão nova, a permissão continua fechada até o administrador reabrir (uma revogação
    anterior não se perde).
  - Restaurar o backup anterior à V20 apaga também tudo o que foi gravado depois dele, marcações inclusive.
