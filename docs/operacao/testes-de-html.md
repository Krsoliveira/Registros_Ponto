# Testes de interpolação HTML

Execute `npm ci --ignore-scripts` e `npm test` com Node.js 18 ou superior. A CI executa os mesmos testes.

O analisador lê os scripts de `static/js` com Acorn e examina interpolações em templates que contêm tags HTML. Chamadas diretas a `escapeHtml` e literais são aceitos. Expressões compostas exigem revisão, mesmo quando uma parte usa escape.

O arquivo `src/test/javascript/html-interpolacoes-legadas.json` registra as ocorrências existentes por script, expressão e contexto do template. Uma mudança no HTML ao redor também exige revisão. Confira a origem dos valores antes de atualizar a lista. Prefira aplicar escape ao texto livre ou usar `textContent`.

O teste é uma proteção estática contra novas interpolações. Ele não acompanha o fluxo de dados entre funções nem verifica todo uso de `innerHTML` ou HTML construído por concatenação. A cobertura em navegador está registrada na issue #105.

As regras locais em `config/semgrep` verificam fluxos de fontes externas conhecidas para atribuições diretas de HTML. A regra limita o alerta a valores diretos para reduzir falsos positivos em funções de renderização. Templates e fluxos entre funções exigem outras verificações. Execute os exemplos com `semgrep --test --config config/semgrep/frontend-xss.yml config/semgrep/frontend-xss.js`.
