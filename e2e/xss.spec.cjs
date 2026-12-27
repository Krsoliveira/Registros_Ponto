const { test, expect } = require('@playwright/test');
const { randomUUID } = require('node:crypto');

const entrada = 'Pessoa fictícia "><img src=x onerror="window.__xss=1">';

test.beforeEach(async ({ page }) => {
  if (process.env.TESTAR_TRUSTED_TYPES === 'report') {
    await page.addInitScript(() => {
      window.__violacoesTT = [];
      document.addEventListener('securitypolicyviolation', evento => {
        if (evento.effectiveDirective === 'require-trusted-types-for') {
          window.__violacoesTT.push([new URL(evento.sourceFile || location.href).pathname, evento.lineNumber]);
        }
      });
    });
  }
});

test.afterEach(async ({ page }, info) => {
  if (process.env.TESTAR_TRUSTED_TYPES === 'report' && !page.isClosed()) {
    const locais = await page.evaluate(() => [...new Set((window.__violacoesTT || []).map(x => x.join(':')))])
      .catch(() => []);
    console.log(info.title + ' — locais Trusted Types: ' + locais.join(', '));
  }
});

async function entrar(page, perfil) {
  const pessoa = {
    id: 1, nome: entrada, matricula: 'M001', ativo: true,
    estabelecimentoId: 1, cargaHorariaSemanal: 40, perfil, perfilLabel: perfil,
  };
  const marca = {
    nsr: 1, data: '01/01/2026', hora: '09:00', horario: '09:00',
    instanteMarcacao: '2026-01-01T09:00:00-03:00',
    tipo: 'ENTRADA', tipoMarcacao: 'ENTRADA', tipoLabel: entrada,
    nomeLocal: entrada, nomeFuncionario: entrada, matricula: 'M001',
  };
  const pagina = itens => ({ itens, pagina: 0, total: itens.length, totalPaginas: 1 });
  await page.addInitScript(() => { window.__xss = 0; });
  await page.route('**/api/**', async route => {
    const rota = new URL(route.request().url()).pathname;
    const respostas = {
      '/api/auth/login': {
        token: 'sessao-ficticia', login: 'conta-ficticia', perfil,
        nomeFuncionario: entrada, funcionarioId: perfil === 'FUNCIONARIO' ? 1 : null,
      },
      '/api/permissoes/minhas': { recursos: ['ADMIN', 'RH'].includes(perfil) ? ['FUNCIONARIO_CRUD'] : [] },
      '/api/dashboard/admin': {
        totalFuncionarios: 1, funcionariosComPontoAberto: 0, totalHorasSemana: 0,
        totalHorasMes: 0, horasPorDia: [], topHorasExtras: [], ultimosRegistros: [marca],
      },
      '/api/dashboard/funcionario': {
        horasSemana: 0, horasMes: 0, horasExtras: 0, saldoBancoHoras: 0,
        saldoFormatado: '0h', horasPorDia: [], historicoRecente: [marca],
      },
      '/api/estabelecimentos/opcoes': [],
      '/api/funcionarios': [pessoa],
      '/api/auditoria/funcionarios': pagina([pessoa]),
      '/api/auditoria/marcacoes': pagina([marca]),
    };
    if (!(rota in respostas)) {
      await route.fulfill({ status: 404, body: 'Rota de teste não configurada.' });
      return;
    }
    await route.fulfill({
      json: respostas[rota],
      headers: { 'X-Total-Count': '1' },
    });
  });
  await page.goto('/index.html');
  await page.locator('#login').fill('conta-ficticia');
  await page.locator('#senha').fill(randomUUID());
  await page.locator('#loginBtn').click();
  await expect(page).toHaveURL(/dashboard\.html/);
}

async function conferirTextoSeguro(page, elemento) {
  await expect(elemento).toContainText(entrada);
  await expect(page.locator('img[onerror]')).toHaveCount(0);
  expect(await page.evaluate(() => window.__xss)).toBe(0);
}

for (const perfil of ['ADMIN', 'RH']) {
  test(perfil + ' exibe dados de funcionário como texto', async ({ page }) => {
    await entrar(page, perfil);
    await page.locator('[data-view="funcionarios"]').click();
    await conferirTextoSeguro(page, page.locator('#tableFuncionarios tbody'));
  });
}

test('funcionário vê histórico sem interpretar HTML', async ({ page }) => {
  await entrar(page, 'FUNCIONARIO');
  await conferirTextoSeguro(page, page.locator('#tableHistorico tbody'));
});

test('auditor consulta funcionário e marcações sem interpretar HTML', async ({ page }) => {
  await entrar(page, 'AUDITOR');
  await conferirTextoSeguro(page, page.locator('#tableAuditoriaFuncionarios tbody'));
  await page.locator('#tableAuditoriaFuncionarios button[data-acao="auditoriaSelecionar"]').click();
  await page.locator('#btnConsultarAuditoria').click();
  await conferirTextoSeguro(page, page.locator('#tableAuditoriaMarcacoes tbody'));
});

test('controle positivo detecta execução quando a inserção é insegura', async ({ page }, info) => {
  test.skip(info.project.name !== 'sem-csp', 'O controle exige CSP desativada.');
  await page.goto('/index.html');
  await page.evaluate(texto => { document.body.innerHTML = texto; }, entrada);
  await expect.poll(() => page.evaluate(() => window.__xss)).toBe(1);
});
