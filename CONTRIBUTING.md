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

**Fluxo**
1. Atualize `developer` (`git checkout developer && git pull`)
2. Crie a branch: `git checkout -b feat/minha-feature`
3. Commits pequenos e frequentes
4. Push + Pull Request para `developer`
5. CI verde → review → merge

`main` deve refletir o que está estável. Evite commit direto em `main`.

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
- Poucas branches mortas (apague após merge)
- Zero secrets no repositório
