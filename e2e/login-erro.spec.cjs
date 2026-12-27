const { test, expect } = require('@playwright/test');

async function erroAnunciado(page, texto) {
  const aviso = page.locator('#loginError');
  await expect(aviso).toBeVisible();
  await expect(aviso).toHaveAttribute('role', 'alert');
  await expect(aviso).toHaveText(texto);
  await expect(aviso).toBeFocused();
}

test('o erro do login é anunciado e recebe o foco', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'O anúncio do erro não depende da CSP.');

  await page.route('**/api/auth/login', route =>
    route.fulfill({ status: 401, body: 'Login ou senha incorretos.' }),
  );
  await page.goto('/index.html');
  await page.locator('#login').fill('conta-ficticia');
  await page.locator('#senha').fill('senha-errada');
  await page.locator('#loginBtn').click();
  await erroAnunciado(page, 'Login ou senha incorretos.');
});

test('o bloqueio do login é anunciado e recebe o foco', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'O anúncio do erro não depende da CSP.');

  await page.route('**/api/auth/login', route =>
    route.fulfill({
      status: 429,
      headers: { 'Retry-After': '30' },
      body: 'Muitas tentativas.',
    }),
  );
  await page.goto('/index.html');
  await page.locator('#login').fill('conta-ficticia');
  await page.locator('#senha').fill('senha-errada');
  await page.locator('#loginBtn').click();
  await erroAnunciado(
    page,
    'O login ficou pausado após várias tentativas incorretas, mesmo com a senha certa. Tente de novo quando o botão voltar.',
  );
});

test('o aviso de sessão encerrada recebe o foco ao abrir o login', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'O anúncio do erro não depende da CSP.');

  await page.goto('/index.html?motivo=sessao-expirada');
  await erroAnunciado(page, 'Sua sessão expirou. Entre novamente.');
});
