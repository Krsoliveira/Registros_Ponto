# Testes de XSS no navegador

Na pasta `e2e`, execute `npm ci`, `npx playwright install chromium` e `npm test` com Node.js 20 ou superior. A CI instala também as dependências de sistema do Chromium.

O servidor local serve os arquivos reais do frontend. O Playwright intercepta a API e fornece apenas dados fictícios. Os testes exercitam login, listagens de funcionários, histórico e consulta do auditor com conteúdo HTML malicioso.

Cada fluxo roda com a política de conteúdo da aplicação, incluindo Trusted Types, e com a CSP desativada no navegador de teste. O segundo cenário revela inserções inseguras que a CSP poderia bloquear. Um controle positivo comprova que o teste detecta execução nessa condição. A política do servidor de teste espelha a configuração Java e precisa ser mantida em sincronia.

Esta etapa cobre a segurança da renderização. A integração com PostgreSQL, os fluxos restantes, a acessibilidade com axe e as larguras de tela seguem no escopo da issue #105.
