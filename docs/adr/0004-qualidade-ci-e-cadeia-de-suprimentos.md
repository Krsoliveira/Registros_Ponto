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

## Adendo (2026-11-28): SBOM por versão, anexado à release da `main`
- **Contexto**: não havia inventário do que roda. Diante de um CVE novo, saber se a versão em produção é afetada exigia reconstruir e varrer a imagem de novo. Também não existiam tags nem releases: a versão de produção era só um merge commit.
- **Decisão**: SBOM em **CycloneDX JSON**, gerado pelo mesmo Trivy já fixado por digest (`deploy/gerar-sbom.sh`), das duas imagens (aplicação e proxy). Cobre as bibliotecas Java de dentro do JAR e os pacotes do Alpine (167 componentes na aplicação: 93 Maven e 73 apk). Em todo PR, sai como artefato do CI (30 dias). Em cada merge na `main`, o workflow `release.yml` cria a tag por data `vAAAA.MM.DD` (com `-2`, `-3`... no mesmo dia) e uma GitHub Release com os dois SBOMs e o `SHA256SUMS`. Só esse job tem `contents: write`.
- **Alternativas**: plugin CycloneDX do Maven (dependência nova e não cobre a imagem base); SBOM só como artefato do CI (expira); versão semântica na tag (exige decidir o número a cada release).
- **Limite conhecido**: o Railway constrói a própria imagem a partir da `main`. As bases estão fixadas por digest, mas o `apk upgrade` do build pode trazer um pacote do Alpine mais novo entre o build do Railway e o do workflow, minutos depois. A garantia total exige publicar a imagem num registry e o Railway usá-la.
- **Consequências**: o job de imagem do CI e o de release baixam a base Java do Trivy (cerca de 2 min) uma vez por job, num volume compartilhado entre o scan e o SBOM. Falha no `release.yml` não bloqueia o deploy: repete-se pelo `workflow_dispatch`, e uma reexecução no mesmo commit reaproveita a tag.
