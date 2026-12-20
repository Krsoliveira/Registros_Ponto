# ADR-0014: Apache PDFBox para gerar PDF

- **Status**: Aceita
- **Data**: 2026-12-20

## Contexto

O espelho de ponto (#231) é o primeiro PDF que o sistema gera. O comprovante assinado (#31) e os demais documentos da [spec de arquivos fiscais](../specs/2026-11-rep-p-comprovante-e-arquivos-fiscais.md) vão precisar do mesmo. O projeto usa Java 21.

## Decisão

Usar o **Apache PDFBox** (`org.apache.pdfbox:pdfbox`, linha 3.0, a partir da 3.0.8), licença Apache 2.0. O desenho do documento fica atrás de uma classe do projeto, e a montagem dos dados não conhece a biblioteca.

## Alternativas descartadas

| Alternativa | Por que não |
|-------------|-------------|
| OpenPDF | Tem tabelas prontas, mas a versão atual (4.x) exige Java 25; ficar numa linha anterior é começar atrasado. Licença MPL ou LGPL |
| iText | Licença AGPL ou comercial |
| HTML convertido em PDF | Mais dependências e superfície (parser de HTML e CSS) para um documento tabular |
| Imprimir pelo navegador | O documento dependeria do aparelho, e o funcionário poderia alterá-lo antes de salvar |

## Consequências

- Tabela, quebra de linha e quebra de página são desenhadas pelo código do projeto.
- As fontes padrão do PDF não têm todos os caracteres; o que faltar precisa ser substituído antes de desenhar.
- Falhas conhecidas conferidas em 20/12/2026: as recentes (CVE-2026-23907 e CVE-2026-33929) são do módulo de exemplos, que não usamos, e estão corrigidas na 3.0.8. O Dependency-Check semanal e o Trivy passam a cobrir a biblioteca.
- A assinatura digital continua reservada ao ADR-0007; esta decisão não a antecipa.
