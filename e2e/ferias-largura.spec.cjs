const { test, expect } = require('@playwright/test');
const { randomUUID } = require('node:crypto');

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

async function caixa(page, seletor) {
  return page.locator(seletor).evaluate(el => ({
    scroll: el.scrollWidth,
    client: el.clientWidth,
  }));
}

async function cabeNoFormulario(page, seletor) {
  const form = await page.locator('#formFerias').boundingBox();
  const campo = await page.locator(seletor).boundingBox();
  expect(campo).not.toBeNull();
  expect(campo.x + campo.width).toBeLessThanOrEqual(form.x + form.width + 1);
}

test('o menu de Férias mostra o ícone e o histórico pede o colaborador', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'O ícone e o histórico não dependem da CSP.');
  await page.setViewportSize({ width: 1280, height: 800 });
  await page.addInitScript(() => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({
      login: 'conta-ficticia', perfil: 'RH', nomeFuncionario: 'Pessoa fictícia', matricula: 'M001',
    }));
  });
  await page.route('**/api/**', async (route) => {
    const rota = new URL(route.request().url()).pathname;
    if (rota === '/api/permissoes/minhas') return route.fulfill({ json: { recursos: ['FUNCIONARIO_CRUD'] } });
    if (rota === '/api/dashboard/funcionario') {
      return route.fulfill({ json: {
        horasSemana: 0, horasMes: 0, horasExtras: 0, saldoFormatado: '0h', saldoBancoHoras: 0,
        dentroDoTrabalho: false, horasPorDia: [], historicoRecente: [],
      } });
    }
    if (rota === '/api/ponto/pendencias') return route.fulfill({ json: [] });
    if (rota === '/api/funcionarios') {
      return route.fulfill({ json: [{ id: 1, nome: 'Pessoa fictícia', matricula: 'M001', ativo: true }], headers: { 'X-Total-Count': '1' } });
    }
    return route.fulfill({ status: 404, body: 'Rota de teste não configurada.' });
  });
  await page.goto('/dashboard.html');
  const icone = page.locator('[data-view="ferias"] i');
  await expect(icone).toBeVisible();
  const desenho = await icone.evaluate((el) => getComputedStyle(el, '::before').content);
  expect(desenho).not.toBe('none');
  expect(desenho).not.toBe('normal');
  await page.locator('[data-view="ferias"]').click();
  await expect(page.locator('#tableFerias tbody')).toContainText('Selecione um colaborador para ver o histórico de férias.');
  await expect(page.locator('#feriasInicio')).toHaveCSS('color-scheme', 'dark');
});

test('formulário de férias cabe no painel em 1280 px e empilha em 390 px', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'A largura não depende da CSP.');
  await page.setViewportSize({ width: 1280, height: 900 });
  await entrarComoRh(page);
  await page.locator('[data-view="ferias"]').click();
  await expect(page.locator('#formFerias')).toBeVisible();
  await page.locator('#feriasInicio').fill('2026-12-28');
  await page.locator('#feriasFim').fill('2026-12-31');

  const form = await caixa(page, '#formFerias');
  expect(form.scroll).toBeLessThanOrEqual(form.client);
  const painel = await page.locator('#view-ferias .panel').first().locator('.panel-body').evaluate(el => ({
    scroll: el.scrollWidth,
    client: el.clientWidth,
  }));
  expect(painel.scroll).toBeLessThanOrEqual(painel.client);
  await cabeNoFormulario(page, '#feriasInicio');
  await cabeNoFormulario(page, '#feriasFim');
  await expect(page.locator('#feriasInicio')).toHaveValue('2026-12-28');
  await expect(page.locator('#feriasFim')).toHaveValue('2026-12-31');

  await page.setViewportSize({ width: 390, height: 844 });
  const colunas = await page.locator('#formFerias .field-row').evaluate(
    el => getComputedStyle(el).gridTemplateColumns.trim().split(/\s+/).length,
  );
  expect(colunas).toBe(1);
  const formEstreito = await caixa(page, '#formFerias');
  expect(formEstreito.scroll).toBeLessThanOrEqual(formEstreito.client);
  const pagina = await page.evaluate(() => ({
    scroll: document.documentElement.scrollWidth,
    client: document.documentElement.clientWidth,
  }));
  expect(pagina.scroll).toBeLessThanOrEqual(pagina.client);
});
