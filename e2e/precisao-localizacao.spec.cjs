const { test, expect } = require('@playwright/test');

async function abrirMarcacao(page, precisao) {
  await page.addInitScript(() => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({
      login: 'conta-ficticia',
      perfil: 'FUNCIONARIO',
      nomeFuncionario: 'Pessoa fictícia',
      matricula: 'M001',
      funcionarioId: 1,
    }));
  });
  await page.route('**/api/**', async route => {
    const rota = new URL(route.request().url()).pathname;
    if (rota === '/api/permissoes/minhas') return route.fulfill({ json: { recursos: [] } });
    if (rota === '/api/dashboard/funcionario') {
      return route.fulfill({
        json: {
          horasSemana: 0,
          horasMes: 0,
          horasExtras: 0,
          saldoFormatado: '0h',
          saldoBancoHoras: 0,
          dentroDoTrabalho: false,
          horasPorDia: [],
          historicoRecente: [],
        },
      });
    }
    if (rota === '/api/ponto/pendencias') return route.fulfill({ json: [] });
    if (rota === '/api/ponto/tipos-disponiveis') {
      return route.fulfill({
        json: {
          dentroDoTrabalho: false,
          cadastroCompleto: true,
          tipos: [{ tipo: 'ENTRADA', label: 'Entrada', cor: 'green' }],
        },
      });
    }
    await route.fulfill({ status: 404, body: 'Rota de teste não configurada.' });
  });
  await page.context().grantPermissions(['geolocation']);
  await page.context().setGeolocation({
    latitude: -17.83742,
    longitude: -50.92744,
    accuracy: precisao,
  });
  await page.goto('/dashboard.html');
  await page.locator('[data-view="ponto"]').click();
  await page.getByRole('button', { name: 'Entrada' }).click();
  await expect(page.locator('#pontoForm')).toBeVisible();
}

test('precisão boa aparece em verde, com a coordenada e os metros', async ({ page }) => {
  await abrirMarcacao(page, 40);
  const aviso = page.locator('#geoStatus');
  await expect(aviso).toHaveClass(/geo-ok/);
  await expect(aviso).toContainText('precisão de cerca de 40 m');
  await expect(aviso).toContainText('-17.837420, -50.927440');
  await expect(page.locator('.geo-aviso')).toContainText(
    'A localização só é guardada para você e para a auditoria',
  );
  await expect(page.getByRole('button', { name: 'Tentar novamente' })).toHaveCount(0);
});

test('precisão baixa avisa, deixa tentar de novo e não impede a marcação', async ({ page }) => {
  await abrirMarcacao(page, 350);
  const aviso = page.locator('#geoStatus');
  await expect(aviso).toHaveClass(/geo-warn/);
  await expect(aviso).toContainText('Precisão baixa: cerca de 350 m');
  await expect(page.getByRole('button', { name: 'Tentar novamente' })).toBeVisible();
  await page.locator('#nomeLocalInput').fill('Portaria');
  await expect(page.locator('#btnConfirmar')).toBeEnabled();

  await page.context().setGeolocation({
    latitude: -17.83742,
    longitude: -50.92744,
    accuracy: 25,
  });
  await page.getByRole('button', { name: 'Tentar novamente' }).click();
  await expect(aviso).toHaveClass(/geo-ok/);
  await expect(aviso).toContainText('precisão de cerca de 25 m');
});

test('precisão acima de 1 km explica a estimativa do computador e mantém a marcação sem GPS', async ({ page }) => {
  await abrirMarcacao(page, 1800);
  const aviso = page.locator('#geoStatus');
  await expect(aviso).toHaveClass(/geo-error/);
  await expect(aviso).toContainText('cerca de 1800 m');
  await expect(aviso).toContainText('Wi-Fi ou IP');
  await expect(aviso).toContainText('celular com GPS');
  await page.getByRole('button', { name: 'Prosseguir sem GPS' }).click();
  await expect(aviso).toContainText('Registro sem localização GPS');
  await page.locator('#nomeLocalInput').fill('Portaria');
  await expect(page.locator('#btnConfirmar')).toBeEnabled();
});
