# Trusted Types no frontend

A CSP exige Trusted Types nos navegadores compatíveis e permite duas políticas: a interna do DOMPurify e `ponto-sw`. O frontend usa `textContent` ou `replaceChildren` para texto e limpeza. Fragmentos HTML passam por `renderizarHtml` ou `adicionarHtml`, que sanitizam o conteúdo e inserem nós no contexto adequado.

A política `ponto-sw` só aceita `/sw.js` da própria origem, sem consulta nem fragmento. O registro do service worker passa por ela. Não crie políticas que devolvam a entrada sem sanitização ou sem essa conferência. A CSP continua necessária nos navegadores que não aplicam Trusted Types.

## Validação

Na pasta `frontend-deps`, execute `npm ci`, `npm run verificar`, `npx playwright install chromium` e `npm test`. O teste confirma o bloqueio de inserção direta, a sanitização e a preservação de tabelas e opções.

## Atualização do sanitizador

O pacote oficial DOMPurify fica fixado em `frontend-deps/package-lock.json`. O arquivo servido localmente está em `static/vendor/dompurify-3.5.2`, sob a licença Apache 2.0 incluída na pasta. A CI compara os arquivos com o pacote instalado.

Ao atualizar a versão, execute `npm ci` e `npm run vendor` em `frontend-deps`. Atualize a referência em `dashboard.html` e no teste de navegador, remova a pasta da versão anterior após conferir as referências e rode os testes. O Dependabot acompanha o pacote e a auditoria semanal verifica vulnerabilidades.

## Reversão

Se a imposição bloquear um fluxo em produção, retire `require-trusted-types-for` e `trusted-types` da CSP em uma nova entrega. Preserve a sanitização e investigue o fluxo afetado. A reversão exige publicação da aplicação.
