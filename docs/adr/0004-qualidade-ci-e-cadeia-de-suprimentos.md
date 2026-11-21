# ADR-0004: Qualidade, CI e cadeia de suprimentos

- **Status**: Aceita (plano aprovado por Kaique em 2026-11-20; implementada nos PRs #47, #48, #53 e #63)
- **Data**: 2026-11-20

## Contexto
O projeto não tinha lint, formatador, varredura de segredos, SAST, auditoria de dependências nem proteção da `main`; o segredo do JWT estava versionado. O repositório é privado (e o plano agora é o GitHub Pro). A auditoria inicial achou dezenas de CVEs críticos no Spring Boot 4.0.5.

## Decisão
1. **Lint e formato.** Checkstyle só com regras de erro comum; Spotless com google-java-format estilo **AOSP** (4 espaços, como o código atual) aplicado só aos arquivos alterados em relação à `main` (`ratchetFrom`). Reformatar o legado de uma vez fica na #46.
2. **Hook de pre-commit** (`.githooks/pre-commit`, ativado por `git config core.hooksPath .githooks`): Gitleaks nos arquivos em commit e `./mvnw validate`. Nada de `--no-verify`.
3. **Segredos.** Gitleaks varre o **histórico inteiro** no CI, com `.gitleaks-baseline.json` guardando só o segredo JWT antigo (já descartado, valor redigido).
4. **SAST: Semgrep** (`p/java` e `p/owasp-top-ten`), em contêiner fixado por digest. **CodeQL não está disponível**: em repositório privado ele exige o GitHub Code Security, vendido só para plano Team ou Enterprise (cerca de US$ 30 por committer ao mês).
5. **Cadeia de suprimentos.** Actions e imagens fixadas por SHA/digest; Dependabot semanal com `cooldown` de 7 dias; **OWASP Dependency-Check semanal**, isolado do CI de PR, com o espelho da NVD do próprio projeto, reprovando com CVSS >= 7, conferindo a idade da base e publicando o relatório. Toda dependência nova passa por essa auditoria.
6. **Proteção da `main`.** PR obrigatório e os três checks `Build & Test`, `SAST (Semgrep)` e `Secrets (Gitleaks)`, inclusive para administradores; sem force push nem deleção. `strict` desligado.
7. **Testes.** Integração contra PostgreSQL real (Testcontainers, um contêiner por suíte); testes de abuso de autenticação e autorização; teste de mutação manual ao criar testes novos de regra.

## Alternativas descartadas
| Alternativa | Por que não |
|---|---|
| CodeQL | Indisponível em repositório privado fora de Team/Enterprise |
| Dependency-Check no CI de PR | Baixar a NVD travou CI por horas em outro projeto; isolado e com espelho |
| Reformatar todo o legado agora | Diff gigante misturado a trabalho de outra natureza |
| Gitleaks só por diferença | Não pega segredo que já está no histórico |
| Exigir revisão de pessoa | Projeto de uma pessoa só; o gate são os checks automáticos |

## Consequências
- **Custos**: no Windows com `autocrlf`, o Spotless trata arquivos staged de um merge em andamento como alterados; o hook então barra o commit de merge se vierem arquivos nunca formatados. Solução adotada: formatar esses arquivos num PR à parte (foi o #58).
- O Dependency-Check só prova o que olha: casa por CPE e pode dar falso positivo; falso positivo se trata com supressão datada, nunca desligando o scanner.
- **Riscos**: `main` verde depende dos três checks existirem em todo PR (o workflow não tem filtro de caminho, de propósito).
