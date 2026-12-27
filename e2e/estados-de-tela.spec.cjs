const { test, expect } = require('@playwright/test');

const TELAS = [
  { perfil: 'ADMIN', tela: 'home', visao: '#view-home-admin', falha: '/api/dashboard/admin', vazio: 'admin-vazio' },
  { perfil: 'FUNCIONARIO', tela: 'home', visao: '#view-home-func', falha: '/api/dashboard/funcionario', vazio: 'func-vazio' },
  { perfil: 'AUDITOR', tela: 'home', visao: '#view-home-auditor', falha: '/api/auditoria/funcionarios' },
  { perfil: 'FUNCIONARIO', tela: 'ponto', visao: '#view-ponto', falha: '/api/ponto/tipos-disponiveis', vazio: 'ponto-vazio' },
  { perfil: 'FUNCIONARIO', tela: 'banco', visao: '#view-banco', falha: '/api/banco-horas', vazio: 'banco-vazio' },
  { perfil: 'RH', tela: 'funcionarios', visao: '#view-funcionarios', falha: '/api/funcionarios' },
  { perfil: 'RH', tela: 'incompletas', visao: '#view-incompletas', falha: '/api/ponto/pendencias-da-equipe' },
  { perfil: 'RH', tela: 'tratamento', visao: '#view-tratamento', falha: '/api/ponto/tratamentos/marcacoes', escolher: 'tratamento' },
  { perfil: 'RH', tela: 'ferias', visao: '#view-ferias', falha: '/api/ferias', escolher: 'ferias' },
  { perfil: 'RH', tela: 'escalas', visao: '#view-escalas', falha: '/api/escalas' },
  { perfil: 'ADMIN', tela: 'cargos', visao: '#view-cargos', falha: '/api/cargos' },
  { perfil: 'ADMIN', tela: 'estabelecimentos', visao: '#view-estabelecimentos', falha: '/api/estabelecimentos' },
  { perfil: 'ADMIN', tela: 'feriados', visao: '#view-feriados', falha: '/api/feriados' },
  { perfil: 'ADMIN', tela: 'permissoes', visao: '#view-permissoes', falha: '/api/permissoes/recursos/FUNCIONARIO_CRUD', vazio: 'permissoes-vazio' },
  { perfil: 'FUNCIONARIO', tela: 'relatorio', visao: '#view-relatorio', falha: '/api/ponto/resumo', vazio: 'relatorio-vazio' },
];

function pagina(itens) {
  return { itens, pagina: 0, total: itens.length, totalPaginas: 1 };
}

async function abrir(page, perfil, modo, falha) {
  const pessoa = {
    id: 1, nome: 'Maria d\'Ávila', matricula: 'M001', ativo: true, estabelecimentoId: 1,
    cargaHorariaSemanal: 40, turno: 'Comercial', perfil: 'FUNCIONARIO', perfilLabel: 'Funcionário',
  };
  const colega = { ...pessoa, id: 2, matricula: 'M002', nome: 'João' };
  await page.addInitScript((perfilAtual) => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({
      login: 'conta-ficticia', perfil: perfilAtual, nomeFuncionario: 'Maria',
      matricula: 'M001', funcionarioId: 1,
    }));
  }, perfil);
  await page.route('**/api/**', async (route) => {
    const rota = new URL(route.request().url()).pathname;
    const json = (body, headers = {}) => route.fulfill({ json: body, headers });
    if (falha && rota === falha && modo !== 'vazio') {
      const status = modo === 'sem-permissao' ? 403 : 500;
      return route.fulfill({
        status,
        body: status === 403 ? 'Acesso negado' : 'Falha simulada no servidor.',
        headers: { 'Content-Type': 'text/plain' },
      });
    }
    if (rota === '/api/permissoes/minhas') {
      return json({ recursos: ['ADMIN', 'RH'].includes(perfil) ? ['FUNCIONARIO_CRUD', 'TRATAR_MARCACAO'] : [] });
    }
    if (rota === '/api/dashboard/admin') {
      const vazio = modo === 'vazio';
      return json({
        totalFuncionarios: vazio ? 0 : 1, funcionariosComPontoAberto: 0,
        totalHorasSemana: vazio ? 0 : 8, totalHorasMes: vazio ? 0 : 40,
        horasPorDia: vazio ? [] : [{ dia: '2026-12-21', horas: 8 }],
        topHorasExtras: [], ultimosRegistros: [],
      });
    }
    if (rota === '/api/dashboard/funcionario') {
      return json({
        horasSemana: 0, horasMes: 0, horasExtras: 0, saldoFormatado: '0h', saldoBancoHoras: 0,
        dentroDoTrabalho: false, horasPorDia: [], historicoRecente: [],
      });
    }
    if (rota === '/api/ponto/pendencias' || rota === '/api/ponto/inclusoes') return json([]);
    if (rota === '/api/ponto/tipos-disponiveis') {
      return json({
        dentroDoTrabalho: false, cadastroCompleto: true, tratamentoDeMarcacaoHabilitado: true,
        tipos: modo === 'vazio' ? [] : [{ tipo: 'ENTRADA', label: 'Entrada', cor: 'green' }],
      });
    }
    if (rota === '/api/ponto/tratamentos/marcacoes') return json([], { 'X-Total-Count': '0' });
    if (rota === '/api/banco-horas') {
      return json({
        saldo: 0, saldoFormatado: '0h', totalTrabalhado: 0, totalEsperado: 0, totalCompensado: 0,
        compensacoes: [],
      });
    }
    if (rota === '/api/estabelecimentos/opcoes' || rota === '/api/estabelecimentos') {
      if (rota === '/api/estabelecimentos' && modo === 'vazio') return json([]);
      return json([{ id: 1, nome: 'Sede', documento: '12345678000199', endereco: 'Rua 1', ativo: true, nsrAtual: 0 }]);
    }
    if (rota === '/api/funcionarios') {
      if (modo === 'vazio' && falha === '/api/funcionarios') return json([], { 'X-Total-Count': '0' });
      return json([pessoa, colega], { 'X-Total-Count': '2' });
    }
    if (rota === '/api/recuperacao-senha/pendentes' || rota === '/api/contas') {
      return json([], { 'X-Total-Count': '0' });
    }
    if (rota === '/api/cargos/grupos') return json([{ codigo: 'ATEND', nome: 'Atendimento' }]);
    if (rota === '/api/cargos') {
      if (modo === 'vazio') return json([]);
      return json([{ id: 1, grupoNome: 'Atendimento', ativo: true, funcionarios: 0 }]);
    }
    if (rota === '/api/feriados') return json(modo === 'vazio' ? [] : [{ id: 3, data: '2026-12-24', nome: 'Véspera', tipo: 'FACULTATIVO', nacional: false }]);
    if (rota === '/api/ferias') return json([]);
    if (rota === '/api/ferias/ocorrencias') return json([]);
    if (rota === '/api/escalas') return json([]);
    if (rota === '/api/permissoes/recursos/FUNCIONARIO_CRUD') {
      return json({ perfisPermitidos: [], todosPerfis: modo === 'vazio' ? [] : [{ codigo: 'ADMIN', label: 'Administrador' }] });
    }
    if (rota === '/api/ponto/pendencias-da-equipe') return json([]);
    if (rota === '/api/ponto/resumo') {
      return json({
        nomeFuncionario: pessoa.nome, turno: 'Comercial', cargaHorariaSemanal: 40,
        totalHoras: 0, horasExtras: 0, saldoBancoHoras: 0, registros: [],
      });
    }
    if (rota === '/api/auditoria/funcionarios') return json(pagina(modo === 'vazio' ? [] : [pessoa]));
    if (rota === '/api/auditoria/marcacoes') return json(pagina([]));
    return route.fulfill({ status: 404, body: 'Rota de teste não configurada.' });
  });
  await page.goto('/dashboard.html');
}

async function irPara(page, caso) {
  if (caso.tela !== 'home') {
    await page.locator(`[data-view="${caso.tela}"]`).click();
  }
  if (caso.escolher === 'tratamento') {
    await page.locator('#tratamentoFuncionario').selectOption('M002');
  }
  if (caso.escolher === 'ferias') {
    await page.locator('#feriasFuncionario').selectOption('1');
  }
}

for (const caso of TELAS) {
  test(`${caso.perfil} ${caso.tela}: vazio, erro e sem permissão`, async ({ page }) => {
    await abrir(page, caso.perfil, 'vazio', caso.falha);
    await irPara(page, caso);
    const visao = page.locator(caso.visao);
    await expect(visao.locator('[data-estado="vazio"]').first()).toBeVisible();

    await abrir(page, caso.perfil, 'erro', caso.falha);
    await irPara(page, caso);
    await expect(page.locator(caso.visao).locator('[data-estado="erro"]').first()).toBeVisible();
    await expect(page.locator(caso.visao)).toContainText('Falha simulada no servidor.');

    await abrir(page, caso.perfil, 'sem-permissao', caso.falha);
    await irPara(page, caso);
    await expect(page.locator(caso.visao).locator('[data-estado="sem-permissao"]').first()).toBeVisible();
  });
}

test('confirmação nomeia o cargo e o conteúdo longo cabe na lista', async ({ page }) => {
  test.setTimeout(60000);
  const longo = 'A'.repeat(80);
  await page.addInitScript(() => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({
      login: 'admin', perfil: 'ADMIN', nomeFuncionario: 'Admin', matricula: null, funcionarioId: null,
    }));
  });
  const muitos = Array.from({ length: 10000 }, (_, i) => ({
    id: i + 1, grupoNome: i === 0 ? longo : `Cargo ${i}`, ativo: true, funcionarios: i === 0 ? 0 : 1,
  }));
  await page.route('**/api/**', async (route) => {
    const rota = new URL(route.request().url()).pathname;
    if (rota === '/api/permissoes/minhas') return route.fulfill({ json: { recursos: [] } });
    if (rota === '/api/dashboard/admin') {
      return route.fulfill({ json: {
        totalFuncionarios: 0, funcionariosComPontoAberto: 0, totalHorasSemana: 0, totalHorasMes: 0,
        horasPorDia: [], topHorasExtras: [], ultimosRegistros: [],
      } });
    }
    if (rota === '/api/cargos/grupos') return route.fulfill({ json: [] });
    if (rota === '/api/cargos') return route.fulfill({ json: muitos });
    return route.fulfill({ status: 404, body: 'Rota de teste não configurada.' });
  });
  await page.goto('/dashboard.html');
  await page.locator('[data-view="cargos"]').click();
  await expect(page.locator('#tableCargos tbody tr')).toHaveCount(10000);
  await expect(page.locator('#tableCargos')).toContainText(longo);
  await page.locator('#tableCargos tbody tr').first().getByRole('button', { name: /Excluir/ }).click();
  const dialogo = page.getByRole('dialog');
  await expect(dialogo).toContainText(`Excluir o cargo ${longo}?`);
  await expect(dialogo).toContainText('Isso não pode ser desfeito.');
  await dialogo.getByRole('button', { name: 'Cancelar' }).click();
  await expect(dialogo).toBeHidden();
  await expect(page.locator('#tableCargos tbody tr')).toHaveCount(10000);
});
