# ADR-0005: Fluxo de trabalho com issues e PRs pequenos

- **Status**: Aceita (adotado por Kaique em 2026-11-20; PR #44)
- **Data**: 2026-11-20

## Contexto
O trabalho era feito em branches sem rastreio de motivo, e `main` e `developer` tinham divergido (o PR #11 foi mesclado direto na `main`). Com valor trabalhista em jogo, é preciso saber por que cada mudança existe e provar que cada regra tem teste.

## Decisão
1. **Issue primeiro**, com contexto e critérios de aceite verificáveis (templates em `.github/ISSUE_TEMPLATE/`). Labels por tema e milestone por fase; o épico #43 lista tudo. Mudança de alto risco (autenticação, autorização, schema, API pública, dado pessoal) leva **plano na issue e aprovação antes do código**.
2. **Uma issue, uma branch, um PR** com `Closes #N`, criada a partir da `main` atualizada. Commits pequenos em Conventional Commits, sem assinatura de ferramenta de IA.
3. **Merge commit**, não squash. A `main` está protegida (ADR-0004).
4. **Teste vermelho entra no PR da correção.** Defeito encontrado em teste vira issue; o teste que o reproduz volta junto da correção (reproduzir, ver falhar, corrigir, ver passar). **Nunca** se marca como `@Disabled` nem se enfraquece um teste para o pipeline passar.
5. **PRs que dependem de outro** partem da branch dele mas apontam para a `main`, e são mesclados em ordem. PR com base em outra branch de feature não recebe CI.
6. **Specs** versionadas em `docs/specs/` para funcionalidade média ou grande; decisão cara de desfazer vira ADR.

## Alternativas descartadas
| Alternativa | Por que não |
|---|---|
| Squash | Faz o Git ver a mesma mudança por dois caminhos e gera conflitos em releases seguintes |
| Commit direto na `main` ou na `developer` | Sem checks, sem rastro |
| PRs empilhados com base em branch de feature | O CI não roda e a base some quando o anterior é mesclado |
| Desativar o teste vermelho para a suíte ficar verde | Esconde defeito de segurança; proibido pela regra do projeto |

## Consequências
- **Pendência**: a branch `developer` continua defasada em relação à `main` (#23). O README ainda a cita no fluxo; a base real é a `main`.
- Dependabot abre PRs sozinho assim que a configuração entra; eles passam pelos mesmos checks e são avaliados como qualquer outro (o #63 foi avaliado com contrato e auditoria antes do merge).
- Verificar sempre o `state` do PR: `mergeable=UNKNOWN` em PR já mesclado não significa "calculando".
