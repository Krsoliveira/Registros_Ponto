const { test, expect } = require('@playwright/test');

const LARGURAS = [320, 375, 390, 768, 1280, 1440, 1920];
// 1280 e 1920 px com zoom de 200% equivalem a estas larguras de layout.
const ZOOM_200 = [640, 960];
const NOME = 'Maria Aparecida dos Santos Oliveira Nascimento';

const TELAS = {
  FUNCIONARIO: ['home', 'ponto', 'banco', 'relatorio'],
  RH: ['home', 'ponto', 'banco', 'funcionarios', 'incompletas', 'tratamento', 'ferias', 'escalas', 'relatorio'],
  ADMIN: [
    'home', 'ponto', 'banco', 'funcionarios', 'incompletas', 'tratamento', 'ferias', 'escalas',
    'cargos', 'estabelecimentos', 'feriados', 'permissoes', 'relatorio',
  ],
  AUDITOR: ['home'],
};

function pagina(itens) {
  return { itens, pagina: 0, total: itens.length, totalPaginas: 1 };
}

async function abrir(page, perfil) {
  const pessoa = {
    id: 1, nome: NOME, matricula: 'M001', ativo: true, estabelecimentoId: 1,
    cargaHorariaSemanal: 40, turno: 'Comercial', perfil: 'FUNCIONARIO', perfilLabel: 'Funcionário',
    cpfMascarado: '***.***.***-00', cargo: { grupoNome: 'Atendimento ao público e recepção' },
  };
  const colega = { ...pessoa, id: 2, matricula: 'M002', nome: 'João da Silva Sauro' };
  await page.addInitScript((perfilAtual) => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({
      login: 'conta-ficticia', perfil: perfilAtual, nomeFuncionario: 'Maria Aparecida dos Santos Oliveira Nascimento',
      matricula: 'M001', funcionarioId: 1, estabelecimentoId: 1,
    }));
  }, perfil);
  await page.route('**/api/**', async (route) => {
    const rota = new URL(route.request().url()).pathname;
    const json = (body, headers = {}) => route.fulfill({ json: body, headers });
    if (rota === '/api/permissoes/minhas') {
      return json({
        recursos: ['ADMIN', 'RH'].includes(perfil) ? ['FUNCIONARIO_CRUD', 'TRATAR_MARCACAO'] : [],
      });
    }
    if (rota === '/api/dashboard/admin') {
      return json({
        totalFuncionarios: 1, funcionariosComPontoAberto: 0, totalHorasSemana: 8, totalHorasMes: 40,
        horasPorDia: [{ dia: '2026-12-21', horas: 8 }],
        topHorasExtras: [{ nome: NOME, horasExtras: 2 }],
        ultimosRegistros: [{ nomeFuncionario: NOME, tipoLabel: 'Entrada', horario: '09:00', nomeLocal: 'Portaria principal' }],
      });
    }
    if (rota === '/api/dashboard/funcionario') {
      return json({
        horasSemana: 8, horasMes: 40, horasExtras: 1, saldoFormatado: '1h', saldoBancoHoras: 1,
        dentroDoTrabalho: false, horasPorDia: [],
        historicoRecente: [{
          data: '21/12/2026', hora: '09:00', tipoMarcacao: 'ENTRADA', tipoLabel: 'Entrada',
          nomeLocal: 'Portaria principal do estabelecimento', latitude: -17.83742, longitude: -50.92744,
        }],
      });
    }
    if (rota === '/api/ponto/pendencias' || rota === '/api/ponto/inclusoes') return json([]);
    if (rota === '/api/ponto/tipos-disponiveis') {
      return json({
        dentroDoTrabalho: false, cadastroCompleto: true, tratamentoDeMarcacaoHabilitado: true,
        tipos: [{ tipo: 'ENTRADA', label: 'Entrada', cor: 'green' }],
      });
    }
    if (rota === '/api/ponto/tratamentos/marcacoes') {
      return json([{
        origem: 'REP', id: 1, horaMarcacao: '2026-12-21T09:00:00', tipoLabel: 'Entrada',
      }], { 'X-Total-Count': '1' });
    }
    if (rota === '/api/banco-horas') {
      return json({
        saldo: 1, saldoFormatado: '1h', totalTrabalhado: 40, totalEsperado: 40, totalCompensado: 0,
        compensacoes: [{ dataCompensacao: '21/12/2026', tipoLabel: 'Folga', horasCompensadas: 2, motivo: 'Compensação de hora extra' }],
      });
    }
    if (rota === '/api/estabelecimentos/opcoes' || rota === '/api/estabelecimentos') {
      return json([{ id: 1, nome: 'Sede administrativa da matriz', documento: '12345678000199', endereco: 'Avenida do centro, 1200', ativo: true, nsrAtual: 12 }]);
    }
    if (rota === '/api/funcionarios') return json([pessoa, colega], { 'X-Total-Count': '2' });
    if (rota === '/api/recuperacao-senha/pendentes') return json([]);
    if (rota === '/api/contas') return json([], { 'X-Total-Count': '0' });
    if (rota === '/api/cargos/grupos') return json([{ codigo: 'ATEND', nome: 'Atendimento' }]);
    if (rota === '/api/cargos') return json([{ id: 1, grupoNome: 'Atendimento ao público', ativo: true }]);
    if (rota === '/api/feriados') {
      return json([{ id: 3, data: '2026-12-24', nome: 'Véspera de Natal', tipo: 'FACULTATIVO', nacional: false }]);
    }
    if (rota === '/api/ferias') return json([{ id: 4, inicio: '2026-12-28', fim: '2026-12-31', canceladaDesde: null }]);
    if (rota === '/api/ferias/ocorrencias') return json([]);
    if (rota === '/api/escalas') {
      return json([{
        id: 5, nome: 'Escala 12x36 da portaria', ativa: true,
        entrada: '07:00:00', saidaIntervalo: '12:00:00', retornoIntervalo: '13:00:00', saidaFinal: '19:00:00',
      }]);
    }
    if (rota === '/api/permissoes/recursos/FUNCIONARIO_CRUD') return json({ perfisPermitidos: ['ADMIN', 'RH'] });
    if (rota === '/api/ponto/pendencias-da-equipe') {
      return json([{ nome: NOME, matricula: 'M001', pendencias: [{ dia: '2026-12-21', mensagem: 'Falta a saída' }] }]);
    }
    if (rota === '/api/ponto/resumo') {
      return json({
        nomeFuncionario: NOME, turno: 'Comercial', cargaHorariaSemanal: 40,
        totalHoras: 40, horasExtras: 2, saldoBancoHoras: 1,
        registros: [{ data: '21/12/2026', hora: '09:00', tipoMarcacao: 'ENTRADA', tipoLabel: 'Entrada', nomeLocal: 'Portaria principal' }],
      });
    }
    if (rota === '/api/auditoria/funcionarios') {
      return json(pagina([{ id: 1, nome: NOME, matricula: 'M001', ativo: true, estabelecimentoId: 1, cpfMascarado: '***.***.***-00' }]));
    }
    if (rota === '/api/auditoria/marcacoes') {
      return json(pagina([{
        nsr: 1, instanteMarcacao: '2026-01-01T09:00:00-03:00', tipoLabel: 'Entrada',
        nomeLocal: 'Portaria principal', latitude: -23.5, longitude: -46.6, hash: 'abcdef1234567890',
      }]));
    }
    return route.fulfill({ status: 404, body: 'Rota de teste não configurada.' });
  });
  await page.goto('/dashboard.html');
}

async function semRolagemDaPagina(page, largura) {
  await page.setViewportSize({ width: largura, height: 800 });
  const sobra = await page.evaluate(
    () => document.documentElement.scrollWidth - document.documentElement.clientWidth,
  );
  expect(sobra, `rolagem horizontal em ${largura}px`).toBeLessThanOrEqual(0);
}

async function abrirTela(page, tela, perfil) {
  await page.setViewportSize({ width: 1280, height: 800 });
  const link = page.locator(`[data-view="${tela}"]`);
  await expect(link).toBeVisible();
  await link.click();
  if (tela === 'home' && perfil === 'AUDITOR') {
    const escolher = page.getByRole('button', { name: /Escolher/ });
    await expect(escolher.first()).toBeVisible();
    await escolher.first().click();
    await page.locator('#btnConsultarAuditoria').click();
    await expect(page.locator('#tableAuditoriaMarcacoes')).toContainText('Portaria principal');
  }
  if (tela === 'relatorio') {
    const matricula = page.locator('#r-matricula');
    if (await matricula.isVisible()) await matricula.fill('M001');
    await page.locator('#r-filtro').selectOption('month');
    await expect(page.locator('#relatorioResult')).toBeVisible();
  }
  if (tela === 'feriados' || tela === 'escalas') {
    const seletor = tela === 'feriados' ? '#fer-estabelecimento' : '#esc-estabelecimento';
    await expect(page.locator(`${seletor} option`)).not.toHaveCount(0);
    const valor = await page.locator(`${seletor} option`).nth(1).getAttribute('value');
    if (valor) await page.locator(seletor).selectOption(valor);
  }
  if (tela === 'ferias') {
    await expect(page.locator('#feriasFuncionario option')).not.toHaveCount(1);
    const valor = await page.locator('#feriasFuncionario option').nth(1).getAttribute('value');
    if (valor) await page.locator('#feriasFuncionario').selectOption(valor);
    await expect(page.locator('#tableFerias')).toContainText('28/12/2026');
  }
  if (tela === 'tratamento') {
    await expect(page.locator('#tratamentoFuncionario option')).not.toHaveCount(1);
    const valor = await page.locator('#tratamentoFuncionario option').nth(1).getAttribute('value');
    if (valor) await page.locator('#tratamentoFuncionario').selectOption(valor);
    await expect(page.locator('#tableTratamento')).toContainText('Conta nas horas');
  }
  if (tela === 'ponto') {
    await page.getByRole('button', { name: 'Entrada' }).click();
    await expect(page.locator('#pontoForm')).toBeVisible();
  }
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
