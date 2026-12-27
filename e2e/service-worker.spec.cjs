const { test, expect } = require('@playwright/test');

test.use({ serviceWorkers: 'allow' });

test('o login registra /sw.js e a política recusa outra URL', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'O bloqueio depende do Trusted Types.');
  const erros = [];
  page.on('console', mensagem => {
    if (mensagem.type() === 'error') erros.push(mensagem.text());
  });
  await page.addInitScript(() => {
    const criar = trustedTypes.createPolicy.bind(trustedTypes);
    trustedTypes.createPolicy = (nome, regras) => {
      if (nome === 'ponto-sw') window.__politicaDoServiceWorker = regras;
      return criar(nome, regras);
    };
  });

  await page.goto('/index.html');
  await expect
    .poll(async () =>
      page.evaluate(async () => {
        const registro = await navigator.serviceWorker.getRegistration('/');
        return registro?.active?.scriptURL || registro?.installing?.scriptURL || registro?.waiting?.scriptURL || '';
      }),
    )
    .toContain('/sw.js');

  expect(erros.filter(texto => texto.includes('TrustedScriptURL'))).toEqual([]);

  const recusas = await page.evaluate(() => {
    const politica = window.__politicaDoServiceWorker;
    const tentar = entrada => {
      try {
        politica.createScriptURL(entrada);
        return 'aceitou';
      } catch (erro) {
        return erro instanceof TypeError ? 'recusou' : erro.name;
      }
    };
    return {
      mesmaOrigem: politica.createScriptURL('/sw.js'),
      outroCaminho: tentar('/outro.js'),
      outraOrigem: tentar('https://exemplo.invalido/sw.js'),
      comConsulta: tentar('/sw.js?v=1'),
    };
  });
  expect(recusas).toEqual({
    mesmaOrigem: '/sw.js',
    outroCaminho: 'recusou',
    outraOrigem: 'recusou',
    comConsulta: 'recusou',
  });
});
