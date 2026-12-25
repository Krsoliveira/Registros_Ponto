# Revisão das interpolações HTML

O inventário da #186 contém 81 ocorrências de expressões em templates HTML. Uma expressão pode ocorrer mais de uma vez. O número não representa 81 vulnerabilidades.

## Resultado

Na leitura dos usos e dos contratos de resposta, não foi identificado um caminho confirmado de texto livre até HTML sem escape. A conclusão depende dos tipos e dos auxiliares atuais e não equivale a uma prova completa de ausência de XSS.

| Grupo observado | Verificação |
| --- | --- |
| Nomes, logins, matrículas, rótulos e justificativas | Os renderizadores examinados usam `escapeHtml` diretamente ou em auxiliares como `botaoDaLinha`, `celulaDeLocal` e os selos de inclusão e desconsideração. |
| IDs, horas, valores e datas | Os usos dependem dos tipos numéricos e temporais dos DTOs. `dataBr` e `horaCurta` não fazem escape por conta própria. |
| Classes, ícones e estados | Os valores examinados vêm de mapas locais ou de alternativas constantes. Os argumentos de `botaoDaLinha` são definidos no código. |
| Fragmentos HTML retornados por funções | `riscada`, ações e selos recebem ou constroem HTML. Os chamadores atuais foram conferidos. Novos chamadores precisam preservar o escape dos dados. |
| Link de localização | A origem do link é fixa e as coordenadas são convertidas em números e validadas antes da montagem. |

## Pontos de atenção

Os testes de navegador da #105 exercitam campos de texto livre em funcionários, contas, escalas, estabelecimentos, feriados, localização e justificativas. Os testes usam dados fictícios.

Os auxiliares de data e hora e os IDs interpolados dependem do contrato da API. Ao alterar esses contratos, revise os pontos de uso. Prefira `textContent` para texto e escape contextual para HTML. O inventário estático não acompanha o fluxo de dados entre funções.
