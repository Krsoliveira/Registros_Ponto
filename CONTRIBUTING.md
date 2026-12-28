# Guia de contribuição

Este documento padroniza branches e commits para o histórico do GitHub ficar claro — útil no dia a dia e na leitura por recrutadores.

## Branches

| Prefixo | Quando usar | Exemplo |
|---------|-------------|---------|
| `feat/` | Nova funcionalidade | `feat/ponto-um-toque` |
| `fix/` | Correção de bug | `fix/banco-horas-dia-incompleto` |
| `chore/` | CI, deps, tooling | `chore/github-actions-ci` |
| `docs/` | Só documentação | `docs/readme-arquitetura` |
| `refactor/` | Melhoria interna | `refactor/extrair-calculo-horas` |
| `release/` | Release da `develop` para a `main` | `release/2026.12.27` |

**Issues primeiro**

Todo trabalho começa numa issue (templates em `.github/ISSUE_TEMPLATE/`) com contexto e critérios de aceite verificáveis, que viram testes. Use as labels por tema (`rep-p`, `seguranca`, `lgpd`, `ci`, `testes`...) e o milestone da fase. Issues maiores ficam listadas num epic. Uma issue gera uma branch e um PR com `Closes #N`; mudança de API pública, schema, autenticação ou dados pessoais descreve riscos e rollback na própria issue antes de codar.

**Fluxo**
1. Atualize a `develop` e confira que a issue existe
2. Crie a branch: `git checkout -b feat/minha-feature`
3. Commits pequenos e frequentes
4. Push + Pull Request para a `develop`
5. CI verde → review → merge

A `develop` publica o staging e a `main` publica a produção. A `main` só recebe release: branch `release/AAAA.MM.DD` criada a partir da `develop`, PR para a `main` com merge commit. Não abra PR da `develop` para a `main`. Evite commit direto em `develop` e em `main`.

O GitHub apaga a branch de origem depois do merge. A `develop` e a `main` ficam.

## Conventional Commits

Formato: `tipo: descrição curta no imperativo`

```
feat: adicionar cadastro de cargos por grupo
fix: exigir matrícula no relatório admin
chore: configurar GitHub Actions para build e testes
docs: documentar fluxo de branches no README
test: cobrir cálculo de dias úteis do banco de horas
```

Evite commits genéricos (`update`, `ajustes`, `wip`). Se estiver incompleto, use branch — não empurre `wip` para `main`.

## Pull Requests

- Título no mesmo estilo do commit principal
- Preencha o template (o que mudou + como testou)
- Um PR = um objetivo (facilita review e o histórico público)

## O que impressões bons no GitHub

- README com stack, como rodar e arquitetura
- Badge de CI passando
- Histórico de PRs mergeados com nomes claros
- Poucas branches mortas (o GitHub apaga a branch depois do merge)
- Zero secrets no repositório
