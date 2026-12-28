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
- ~~Pendência: a branch `developer` continua defasada em relação à `main` (#23).~~ Resolvida no adendo de 2026-11-22.
- Dependabot abre PRs sozinho assim que a configuração entra; eles passam pelos mesmos checks e são avaliados como qualquer outro (o #63 foi avaliado com contrato e auditoria antes do merge).
- Verificar sempre o `state` do PR: `mergeable=UNKNOWN` em PR já mesclado não significa "calculando".

## Adendo (2026-11-22, #23): `develop` publica o staging, `main` publica a produção
- **Contexto**: o deploy (#95) exige dois ambientes, e toda mudança deve passar pelo staging antes da produção.
- **Decisão**: volta a existir a `develop`, criada a partir da `main` (a `developer` antiga, defasada em 128 commits e com um único commit próprio, o merge do PR #10, já contido na `main`, foi descartada). As branches de tarefa partem da `develop` e os PRs apontam para ela; a `develop` publica o staging. A `main` só recebe **release**: PR `develop` → `main` com **merge commit**, que publica a produção. O item 2 da decisão acima passa a dizer `develop` onde diz `main`; o item 5 (PRs empilhados) continua valendo.
- **Cuidado**: a configuração do GitHub "apagar a branch ao mergear" fica **desligada** (um merge `develop` → `main` apagaria a `develop`). Hotfix de produção parte da `main`, vai à `main` e volta à `develop`. O adendo de 2026-12-27 substitui esse cuidado.
- **Consequência**: Dependabot e CI passam a mirar a `develop`. Sem proteção de branch no plano gratuito de repositório privado, a regra é de processo e os checks são o filtro (ADR-0004).

## Adendo (2026-11-28): toda release na `main` ganha tag e GitHub Release
- O merge `develop` → `main` dispara o `release.yml`, que cria a tag por data (`vAAAA.MM.DD`) e a release com notas geradas dos PRs e o SBOM das imagens (ADR-0004, adendo de 2026-11-28). Nada muda no fluxo de branches: a tag é criada pelo workflow, não à mão. O adendo de 2026-12-27 troca a origem do PR de release.

## Adendo (2026-12-27): apagar branch mergeada e release por branch própria
- **Contexto**: a opção do GitHub "Automatically delete head branches" estava desligada para um PR `develop` → `main` não apagar a `develop`. Com isso, dezenas de branches já mergeadas ficavam no remoto.
- **Decisão**: ligar essa opção. Branch de tarefa (`feat/`, `fix/`, `chore/`, `docs/`, `refactor/`, `test/`) some depois do merge na `develop`. A `main` e a `develop` permanecem.
- **Release**: a `develop` não abre o PR para a `main`. Cria-se `release/AAAA.MM.DD` a partir da `develop` validada no staging (sufixo `-2`, `-3`... se houver outra no mesmo dia) e o PR sai dessa branch para a `main`, com merge commit. O GitHub apaga só a branch de release. A `main` continua publicando a produção e o `release.yml` segue igual.
- **Hotfix**: continua partindo da `main`, com branch própria, PR para a `main` e volta para a `develop`. A branch de hotfix também some depois do merge.
- **Cuidado**: um PR aberto direto da `develop` para a `main` apagaria a `develop` no merge. Esse PR não deve ser aberto.
