# Testes de XSS no navegador

Na pasta `e2e`, execute `npm ci`, `npx playwright install chromium` e `npm test` com Node.js 20 ou superior. A CI instala também as dependências de sistema do Chromium.

O servidor local serve os arquivos reais do frontend. O Playwright intercepta a API e fornece apenas dados fictícios. Os testes exercitam login, listagens de funcionários, histórico e consulta do auditor com conteúdo HTML malicioso.

Cada fluxo roda com a política de conteúdo da aplicação, incluindo Trusted Types, e com a CSP desativada no navegador de teste. O segundo cenário revela inserções inseguras que a CSP poderia bloquear. Um controle positivo comprova que o teste detecta execução nessa condição. A política do servidor de teste espelha a configuração Java e precisa ser mantida em sincronia.

Esta etapa cobre a segurança da renderização. O teste `telas-iniciais.spec.cjs` confere axe, larguras de 320 a 1920 px, teclado e estados no login, na troca de senha e na auditoria (#106), inclusive o download do espelho depois de escolher a pessoa. O teste `precisao-localizacao.spec.cjs` simula a geolocalização do Chromium e confere as faixas de precisão na marcação (#125). O teste `responsivo.spec.cjs` confere que cada tela cabe de 320 a 1920 px e com zoom de 200%, que a gaveta do celular prende o foco e que os alvos da marcação têm 44 px (#99). O teste `estados-de-tela.spec.cjs` confere vazio, erro e sem permissão em cada tela com dados, e a confirmação no lugar do `confirm()` (#100). O teste `ferias-largura.spec.cjs` confere o ícone do menu de Férias e o histórico enquanto nenhum colaborador foi escolhido. A integração com PostgreSQL e os fluxos restantes seguem no escopo da issue #105.
