const { test, expect } = require('@playwright/test');
const { randomUUID } = require('node:crypto');

async function marcaCarregada(page, seletor) {
  const imagem = page.locator(seletor);
  await expect(imagem).toBeVisible();
  await expect(imagem).toHaveAttribute('src', '/favicon.svg');
  const carregou = await imagem.evaluate(img => img.complete && img.naturalWidth > 0);
  expect(carregou).toBe(true);
}

async function entrarComoRh(page) {
  const pessoa = {
    id: 1, nome: 'Pessoa fictícia', matricula: 'M001', ativo: true,
    estabelecimentoId: 1, cargaHorariaSemanal: 40, perfil: 'RH', perfilLabel: 'RH',
  };
  await page.route('**/api/**', async route => {
    const rota = new URL(route.request().url()).pathname;
    const respostas = {
      '/api/auth/login': {
        token: 'sessao-ficticia', login: 'conta-ficticia', perfil: 'RH',
        nomeFuncionario: 'Pessoa fictícia', funcionarioId: null,
      },
      '/api/permissoes/minhas': { recursos: ['FUNCIONARIO_CRUD'] },
      '/api/dashboard/admin': {
        totalFuncionarios: 1, funcionariosComPontoAberto: 0, totalHorasSemana: 0,
        totalHorasMes: 0, horasPorDia: [], topHorasExtras: [], ultimosRegistros: [],
      },
      '/api/funcionarios': [pessoa],
    };
    if (!(rota in respostas)) {
      await route.fulfill({ status: 404, body: 'Rota de teste não configurada.' });
      return;
    }
    await route.fulfill({ json: respostas[rota], headers: { 'X-Total-Count': '1' } });
  });
  await page.goto('/index.html');
  await page.locator('#login').fill('conta-ficticia');
  await page.locator('#senha').fill(randomUUID());
  await page.locator('#loginBtn').click();
  await expect(page).toHaveURL(/dashboard\.html/);
}

test('a marca do login e da barra lateral é o favicon', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'A marca não depende da CSP.');
  await page.goto('/index.html');
  await marcaCarregada(page, '.login-header .brand-mark img');
  await page.goto('/trocar-senha.html');
  await marcaCarregada(page, '.login-header .brand-mark img');
  await page.goto('/esqueci-senha.html');
  await marcaCarregada(page, '.login-header .brand-mark img');

  await entrarComoRh(page);
  await marcaCarregada(page, '.sidebar-logo .brand-mark img');
});
