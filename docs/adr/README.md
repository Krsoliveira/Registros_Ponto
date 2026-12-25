# Decisões de arquitetura (ADRs)

Decisão difícil de reverter vira ADR: contexto, alternativas, decisão, consequências. Spec e código apontam para cá, sem copiar o texto.

| ADR | Decisão | Status |
|---|---|---|
| [0001](0001-arquitetura-em-camadas-simples.md) | Arquitetura em camadas simples, com o núcleo da ARP isolado | Aceita |
| [0002](0002-modelo-da-arp.md) | Modelo da ARP: NSR sem lacunas, hash encadeado e imutabilidade | Aceita |
| [0003](0003-banco-postgresql-com-flyway.md) | PostgreSQL 17 com Flyway; fim do SQL Server e do H2 | Aceita |
| [0004](0004-qualidade-ci-e-cadeia-de-suprimentos.md) | Qualidade, CI e cadeia de suprimentos | Aceita |
| [0005](0005-fluxo-de-trabalho-com-issues.md) | Fluxo de trabalho com issues e PRs pequenos | Aceita |
| [0006](0006-seguranca-de-acesso-segredos-perfis-e-autorizacao.md) | Segurança de acesso: segredos, perfis e autorização | Aceita |
| [0008](0008-inclusao-de-marcacao-esquecida-pelo-funcionario.md) | Inclusão de marcação esquecida pelo funcionário, sem aprovação, como passo de teste | Provisória |
| [0010](0010-desconsideracao-de-marcacao-pelo-rh.md) | Desconsideração de marcação pelo RH, sem apagar a original | Provisória |
| 0009 | Não usado aqui (número de decisão do piloto em outra nuvem, não adotada) | |
| [0011](0011-carga-semanal-com-decimais.md) | Carga horária semanal com casas decimais | Aceita |
| 0012 | Não usado aqui (número de decisão do piloto em outra nuvem, não adotada) | |
| [0013](0013-padrao-de-jornada-em-ciclo.md) | Jornada esperada por padrão em ciclo | Aceita |
| [0014](0014-pdfbox-para-gerar-pdf.md) | Apache PDFBox para gerar PDF | Aceita |
| 0007 | Assinatura digital e custódia do certificado (reservado; depende da P1 da spec de arquivos fiscais) | A criar |
