const { test, expect } = require('@playwright/test');
const axePath = require.resolve('axe-core/axe.min.js');

const LARGURAS = [320, 390, 768, 1440, 1920];

async function violacoesGraves(page) {
  await page.addScriptTag({ path: axePath });
  return page.evaluate(async () => {
    const resultado = await axe.run(document, {
      runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'] },
    });
    return resultado.violations
      .filter(v => v.impact === 'critical' || v.impact === 'serious')
      .map(v => `${v.id}: ${v.nodes.map(n => n.target.join(' ')).join(', ')}`);
  });
}

async function conferirLarguras(page) {
  for (const largura of LARGURAS) {
    await page.setViewportSize({ width: largura, height: 800 });
    const sobra = await page.evaluate(
      () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
    );
    expect(sobra, `rolagem horizontal em ${largura}px`).toBeLessThanOrEqual(0);
  }
}

async function abrirAuditor(page, funcionarios, marcacoes) {
  const pessoa = {
    id: 1, nome: 'Pessoa fictícia', matricula: 'M001', ativo: true,
    estabelecimentoId: 1, cpfMascarado: '***.***.***-00',
  };
  const marca = {
    nsr: 1, instanteMarcacao: '2026-01-01T09:00:00-03:00', tipoLabel: 'Entrada',
    nomeLocal: 'Portaria', latitude: -23.5, longitude: -46.6, hash: 'abcdef123456',
  };
  const pagina = itens => ({ itens, pagina: 0, total: itens.length, totalPaginas: 1 });
  await page.addInitScript(() => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({
      login: 'conta-ficticia', perfil: 'AUDITOR', nomeFuncionario: 'Pessoa fictícia', matricula: 'M001',
    }));
  });
  await page.route('**/api/**', async route => {
    const rota = new URL(route.request().url()).pathname;
    if (rota === '/api/permissoes/minhas') return route.fulfill({ json: { recursos: [] } });
    if (rota === '/api/auditoria/funcionarios') {
      return route.fulfill({ json: pagina(funcionarios === 'vazio' ? [] : [pessoa]) });
    }
    if (rota === '/api/auditoria/marcacoes') {
      if (marcacoes === 'erro') return route.fulfill({ status: 500, body: 'Não foi possível consultar.' });
      return route.fulfill({ json: pagina(marcacoes === 'vazio' ? [] : [marca]) });
    }
    if (rota === '/api/espelho') {
      return route.fulfill({
        status: 200,
        contentType: 'application/pdf',
        headers: { 'Content-Disposition': 'attachment; filename="espelho-M001-2026-12.pdf"' },
        body: '%PDF-1.4 espelho ficticio',
      });
    }
    await route.fulfill({ status: 404, body: 'Rota de teste não configurada.' });
  });
  await page.goto('/dashboard.html');
  await expect(page.locator('#pageTitle')).toHaveText('Auditoria');
  await expect(page.locator('#view-home-auditor')).toBeVisible();
}

test('login, troca de senha e auditoria passam no axe e cabem de 320 a 1920 px', async ({ page }, info) => {
  test.skip(info.project.name !== 'sem-csp', 'O axe entra como script e a CSP bloqueia essa injeção.');

  await page.goto('/index.html');
  await expect(page.locator('#login')).toHaveAttribute('autocomplete', 'username');
  await expect(page.locator('#senha')).toHaveAttribute('autocomplete', 'current-password');
  expect(await violacoesGraves(page)).toEqual([]);
  await conferirLarguras(page);

  await page.addInitScript(() => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({ login: 'conta-ficticia', perfil: 'FUNCIONARIO', matricula: 'M001' }));
  });
  await page.goto('/trocar-senha.html');
  await expect(page.locator('#senhaAtual')).toHaveAttribute('autocomplete', 'current-password');
  await expect(page.locator('#novaSenha')).toHaveAttribute('autocomplete', 'new-password');
  await expect(page.locator('.regras-senha')).toContainText('ao menos 10 caracteres');
  await expect(page.locator('.regras-senha')).toContainText('login e da matrícula');
  await expect(page.locator('.regras-senha')).toContainText('senhas comuns');
  await expect(page.locator('#avisoSessao')).toContainText('outras sessões desta conta são encerradas');
  expect(await violacoesGraves(page)).toEqual([]);
  await conferirLarguras(page);

  await abrirAuditor(page, 'lista', 'lista');
  expect(await violacoesGraves(page)).toEqual([]);
  await page.locator('#tableAuditoriaFuncionarios button[data-acao="auditoriaSelecionar"]').click();
  await page.locator('#btnConsultarAuditoria').click();
  await expect(page.locator('#tableAuditoriaMarcacoes a.link-mapa')).toBeVisible();
  expect(await violacoesGraves(page)).toEqual([]);
  await conferirLarguras(page);
});

test('o teclado percorre login, troca de senha e auditoria', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'O teclado não depende da CSP.');

  await page.goto('/index.html');
  await page.locator('#login').focus();
  await page.keyboard.press('Tab');
  await expect(page.locator('#senha')).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(page.getByRole('button', { name: 'Mostrar senha' })).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(page.locator('#loginBtn')).toBeFocused();
  await page.getByRole('button', { name: 'Mostrar senha' }).click();
  await expect(page.locator('#senha')).toHaveAttribute('type', 'text');

  await page.addInitScript(() => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({ login: 'conta-ficticia', perfil: 'FUNCIONARIO', matricula: 'M001' }));
  });
  await page.goto('/trocar-senha.html');
  await page.locator('#senhaAtual').focus();
  await page.keyboard.press('Tab');
  await expect(page.locator('#senhaAtual').locator('xpath=following-sibling::button')).toBeFocused();

  await abrirAuditor(page, 'lista', 'lista');
  await expect(page.locator('h1#pageTitle')).toHaveText('Auditoria');
  await page.locator('.nav-item[data-view="home"]').focus();
  await expect(page.locator('.nav-item[data-view="home"]')).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(page.getByRole('button', { name: 'Sair da conta' })).toBeFocused();
  await page.locator('#aud-busca').focus();
  await page.keyboard.press('Tab');
  await expect(page.getByRole('button', { name: 'Escolher Pessoa fictícia' })).toBeFocused();
});

test('a troca de senha mostra a força, foca o erro e avisa a sessão', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'O aviso da troca não depende da CSP.');

  await page.addInitScript(() => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({ login: 'conta-ficticia', perfil: 'FUNCIONARIO', matricula: 'M001' }));
  });
  await page.route('**/api/auth/trocar-senha', route =>
    route.fulfill({ status: 400, body: 'A senha atual não confere.' }),
  );
  await page.goto('/trocar-senha.html');
  await page.locator('#novaSenha').fill('curta');
  await expect(page.locator('#forcaSenha')).toContainText('curta demais');
  await page.locator('#novaSenha').fill('frase longa o bastante');
  await expect(page.locator('#forcaSenha')).toContainText('boa');
  await expect(page.locator('#forcaSenha')).not.toContainText(/maiúscula|símbolo obrigat/i);

  await page.locator('#senhaAtual').fill('provisoria');
  await page.locator('#confirmacao').fill('outra frase longa');
  await page.locator('#trocaBtn').click();
  const aviso = page.locator('#trocaMsg');
  await expect(aviso).toBeVisible();
  await expect(aviso).toHaveAttribute('role', 'alert');
  await expect(aviso).toHaveText('As senhas novas não conferem.');
  await expect(aviso).toBeFocused();
});

test('a auditoria mostra período, resultado, coordenada e os estados vazios', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', 'Os estados da auditoria não dependem da CSP.');

  await abrirAuditor(page, 'vazio', 'vazio');
  await expect(page.locator('#tableAuditoriaFuncionarios tbody')).toContainText('Nenhum funcionário para auditar.');
  await expect(page.locator('#aud-inicio')).not.toHaveValue('');
  await expect(page.locator('#aud-fim')).not.toHaveValue('');

  await abrirAuditor(page, 'lista', 'vazio');
  await page.locator('#tableAuditoriaFuncionarios button[data-acao="auditoriaSelecionar"]').click();
  await page.locator('#btnConsultarAuditoria').click();
  await expect(page.locator('#tableAuditoriaMarcacoes tbody')).toContainText('Nenhuma marcação no período.');

  await abrirAuditor(page, 'lista', 'erro');
  await page.locator('#tableAuditoriaFuncionarios button[data-acao="auditoriaSelecionar"]').click();
  await page.locator('#btnConsultarAuditoria').click();
  await expect(page.locator('#audMsg')).toContainText('Não foi possível consultar.');

  await abrirAuditor(page, 'lista', 'lista');
  await expect(page.getByRole('note')).toContainText('indício para conferir a jornada, não uma prova');
  await expect(page.locator('#formEspelhoAuditoria')).toBeHidden();
  await page.locator('#tableAuditoriaFuncionarios button[data-acao="auditoriaSelecionar"]').click();
  await expect(page.locator('#audAlvoNome')).toHaveText('Pessoa fictícia');
  await expect(page.locator('#formEspelhoAuditoria')).toBeVisible();
  const download = page.waitForEvent('download');
  await page.locator('#btnEspelhoAuditoria').click();
  await download;
  await expect(page.locator('#audEspelhoMsg')).toHaveText('Espelho baixado.');
  await page.locator('#btnConsultarAuditoria').click();
  await expect(page.locator('#tableAuditoriaMarcacoes')).toContainText('-23.50000, -46.60000');
  await expect(page.locator('.aviso-coordenada')).toHaveText(
    'A coordenada é um indício para conferir a jornada, não uma prova.',
  );
  await expect(page.locator('#audMsg')).toContainText('Consulta registrada na trilha');
});
