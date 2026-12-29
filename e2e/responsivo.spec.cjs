const { test, expect } = require('@playwright/test');
const { TELAS, abrir, abrirTela } = require('./telas-com-dados.cjs');

const LARGURAS = [320, 375, 390, 768, 1280, 1440, 1920];
// 1280 e 1920 px com zoom de 200% equivalem a estas larguras de layout.
const ZOOM_200 = [640, 960];
async function semRolagemDaPagina(page, largura) {
  await page.setViewportSize({ width: largura, height: 800 });
  const sobra = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(sobra, `rolagem horizontal em ${largura}px`).toBeLessThanOrEqual(0);
}

test('cada tela cabe nas larguras da issue, inclusive com zoom de 200%', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'A largura não depende da CSP.');
  test.setTimeout(180000);
  for (const perfil of Object.keys(TELAS)) {
    await abrir(page, perfil);
    for (const tela of TELAS[perfil]) {
      await abrirTela(page, tela, perfil);
      for (const largura of [...LARGURAS, ...ZOOM_200]) {
        await semRolagemDaPagina(page, largura);
      }
    }
  }
});

test('login e troca de senha cabem nas mesmas larguras', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'A largura não depende da CSP.');
  await page.goto('/index.html');
  for (const largura of [...LARGURAS, ...ZOOM_200]) await semRolagemDaPagina(page, largura);

  await page.addInitScript(() => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({ login: 'conta-ficticia', perfil: 'FUNCIONARIO', matricula: 'M001' }));
  });
  await page.goto('/trocar-senha.html');
  for (const largura of [...LARGURAS, ...ZOOM_200]) await semRolagemDaPagina(page, largura);
});

test('no celular a gaveta prende o foco, fecha com Esc e os alvos da marcação têm 44 px', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'O foco e o toque não dependem da CSP.');
  await page.context().grantPermissions(['geolocation']);
  await page.context().setGeolocation({ latitude: -17.83742, longitude: -50.92744, accuracy: 350 });
  await abrir(page, 'FUNCIONARIO');
  await abrirTela(page, 'ponto', 'FUNCIONARIO');
  await page.setViewportSize({ width: 390, height: 844 });

  const alvos = page.locator('#view-ponto button:visible, #view-ponto input:visible, #sidebarToggle');
  const quantidade = await alvos.count();
  expect(quantidade).toBeGreaterThan(0);
  for (let i = 0; i < quantidade; i++) {
    const caixa = await alvos.nth(i).boundingBox();
    expect(caixa.height, await alvos.nth(i).innerText()).toBeGreaterThanOrEqual(44);
    expect(caixa.width).toBeGreaterThanOrEqual(44);
  }

  await page.locator('#sidebarToggle').click();
  await expect(page.locator('#sidebar')).toHaveClass(/open/);
  for (let i = 0; i < 16; i++) {
    await page.keyboard.press('Tab');
    const dentro = await page.evaluate(() => {
      const ativo = document.activeElement;
      return ativo.id === 'sidebarToggle' || !!ativo.closest('#sidebar');
    });
    expect(dentro).toBe(true);
  }
  await page.keyboard.press('Escape');
  await expect(page.locator('#sidebar')).not.toHaveClass(/open/);
  await expect(page.locator('#sidebarToggle')).toBeFocused();
});

test('no celular a ação da tabela de feriados aparece sem rolar a página', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'A largura não depende da CSP.');
  await abrir(page, 'ADMIN');
  await abrirTela(page, 'feriados', 'ADMIN');
  await page.setViewportSize({ width: 390, height: 844 });
  const remover = page.getByRole('button', { name: /Remover/ });
  await expect(remover).toBeVisible();
  const caixa = await remover.boundingBox();
  expect(caixa.x).toBeGreaterThanOrEqual(0);
  expect(caixa.x + caixa.width).toBeLessThanOrEqual(390);
  await semRolagemDaPagina(page, 390);
});
