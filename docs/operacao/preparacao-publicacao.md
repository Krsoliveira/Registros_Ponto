# Preparação para publicação do repositório

## Segurança e histórico

A revisão de 25/12/2026 manteve a visibilidade existente. Nenhum segredo foi incluído neste relatório.

- `src/main/resources/application.properties` no commit `f544b28` contém o achado histórico aceito em `docs/deploy.md`. A configuração atual usa variável de ambiente.
- O guia de operação registra a troca do `JWT_SECRET` no staging e na produção em 20/12/2026. No staging houve redeploy. A produção permaneceu desligada. A confirmação é documental, pois as variáveis seladas não podem ser lidas de volta.
- A varredura dos demais refs locais encontrou também `docs/operacao/primeiro-staging-gcp.md` no commit `3b37dd3`. Esse commit não é ancestral de `develop` e aparece em refs locais antigos de outro remoto.

Em 25/12/2026, um clone de auditoria das referências anunciadas pelo GitHub incluiu 50 branches, 129 referências de PR e uma tag. A varredura desse clone encontrou somente `src/main/resources/application.properties` no commit `f544b28`. O achado em `docs/operacao/primeiro-staging-gcp.md` não apareceu nesse conjunto publicado.

O Gitleaks sobre o histórico de `HEAD` encontrou somente o caminho de configuração aceito. Com o baseline existente, passou. A varredura de todos os refs locais encontrou os dois caminhos acima. Nenhum valor foi exibido ou incluído no relatório.

Recomenda-se preservar o histórico de `develop` e `main` após confirmar a revogação dos segredos históricos e revisar todos os refs publicados. A reescrita exige coordenação de clones, branches, tags e CI. Se houver credencial ainda válida, rotacioná-la primeiro. Não executar reescrita sem aprovação específica.

## Release proposta

O destino é `main` e a origem é `develop`, com merge commit. Na consulta de 25/12/2026, `develop` estava 129 commits à frente e 3 atrás de `main`. Os commits exclusivos de `main` incluem merges de release e uma atualização de dependências.

A integração dos commits publicados de `main` e `develop` foi simulada em uma cópia temporária e terminou sem conflitos. A atualização do Spring Boot para 4.2.0 já está presente nas duas branches. A simulação não criou commit nem alterou o remoto.

A release leva tratamento de marcações, jornada em ciclo, gestão de acessos e espelho mensal em PDF. O fluxo pode acionar o deploy de produção conforme a configuração do Railway. A produção está documentada como desligada. Confirmar a configuração e obter aprovação para ativação antes de qualquer publicação.

Antes do merge, executar a CI completa no PR, validar staging e conferir migrações e backups. Em caso de falha, seguir o procedimento de rollback de `docs/deploy.md`, avaliar a compatibilidade do schema e preservar os volumes. O merge e o deploy não foram executados nesta preparação.

## Verificações

- A CI do commit `43942e6` em `develop` terminou com sucesso no GitHub Actions. A consulta se refere ao commit remoto anterior a estas alterações.
- `mvn -B clean verify` passou fora do sandbox com acesso ao Docker. Foram 832 testes, sem falhas, erros ou testes ignorados. Checkstyle e Spotless passaram. A execução levou 6 min 49 s.
- O daemon Docker estava acessível fora do sandbox. A primeira tentativa offline executou os testes, mas falhou ao resolver uma dependência na etapa posterior. A repetição com acesso ao Maven Central concluiu o build.
- A varredura de histórico sem baseline retorna o achado aceito em `src/main/resources/application.properties`. Com o baseline, a verificação de `HEAD` passou.

## Metadados propostos

Descrição proposta

> Ponto eletrônico com marcações imutáveis e hash encadeado, trilha de auditoria, JWT e espelho mensal em PDF — Java 21, Spring Boot e PostgreSQL

Topics propostos

`java`, `spring-boot`, `spring-security`, `jwt`, `postgresql`, `security`, `audit-trail`, `docker`, `railway`, `devsecops`.

## Demonstração

As capturas em `docs/imagens/` usam o HTML, CSS e JavaScript do sistema com respostas fictícias locais. O GIF simula o fluxo de marcação até o relatório. O PDF foi produzido pelo `EspelhoPdf` com dados fictícios. Nenhuma captura acessou o staging.

Para regenerar as telas e o GIF, executar `node docs/imagens/gerar-demonstracao.mjs` na raiz com Node 24, Java 21 e Edge instalado. A variável `EDGE_PATH` permite indicar outro navegador compatível com o protocolo de depuração. Para regenerar o PDF, compilar a aplicação e executar `GerarEspelhoDemo.java` com `target/classes`, PDFBox, FontBox, PDFBox IO e Commons Logging no classpath. Renderizar a primeira página com `pdftoppm -f 1 -l 1 -scale-to 1400 -png -singlefile`.
