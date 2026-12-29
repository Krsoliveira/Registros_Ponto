const { test, expect } = require('@playwright/test');
const { NOME, TELAS, abrir, abrirTela } = require('./telas-com-dados.cjs');

const axePath = require.resolve('axe-core/axe.min.js');
const LARGURAS = [1440, 390];
const SO_AXE = 'O axe entra como script e a CSP bloqueia essa injeção.';
const SO_UMA_VEZ = 'Teclado e foco não dependem da CSP.';

async function violacoesGraves(page, onde) {
  if (!(await page.evaluate(() => !!window.axe))) await page.addScriptTag({ path: axePath });
  const achados = await page.evaluate(async () => {
    const resultado = await axe.run(document, {
      runOnly: { type: 'tag', values: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa'] },
    });
    return resultado.violations
      .filter(v => v.impact === 'critical' || v.impact === 'serious')
      .flatMap(v => v.nodes.map(n => `${v.id} ${n.target.join(' ')}: ${n.failureSummary}`));
  });
  return achados.map(a => `${onde} -> ${a}`);
}

async function nasDuasLarguras(page, onde) {
  const achados = [];
  for (const width of LARGURAS) {
    await page.setViewportSize({ width, height: 900 });
    await page.evaluate(() => new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r))));
    achados.push(...await violacoesGraves(page, `${onde} em ${width}px`));
  }
  await page.setViewportSize({ width: 1440, height: 900 });
  return achados;
}

// Completa os dados comuns com os estados que ficam escondidos por padrão.
async function enriquecer(page) {
  const pessoa = {
    id: 1, nome: NOME, matricula: 'M001', ativo: true, estabelecimentoId: 1,
    cargaHorariaSemanal: 40, turno: 'Comercial', perfil: 'FUNCIONARIO', perfilLabel: 'Funcionário',
    cpfMascarado: '***.***.***-00',
  };
  const registro = (tipoMarcacao, extra = {}) => ({
    data: '21/12/2026', hora: '09:00', tipoMarcacao, tipoLabel: tipoMarcacao, nomeLocal: 'Portaria', ...extra,
  });
  const registros = [
    registro('ENTRADA'), registro('SAIDA_INTERVALO'), registro('RETORNO_INTERVALO'),
    registro('SAIDA_INTERMEDIARIA', { incluida: true, justificativa: 'Esqueci de marcar', aposLimiteDoDia: true }),
    registro('SAIDA_FINAL', { desconsiderada: true, motivoDaDesconsideracao: 'Marcação em duplicidade' }),
  ];
  const respostas = {
    '/api/ponto/tipos-disponiveis': {
      dentroDoTrabalho: true, cadastroCompleto: true, tratamentoDeMarcacaoHabilitado: true,
      inclusaoDeMarcacaoHabilitada: true, diasDaJanelaDeInclusao: 30, estabelecimentoId: 1,
      tipos: [
        { tipo: 'ENTRADA', label: 'Entrada', cor: 'green' },
        { tipo: 'SAIDA_INTERVALO', label: 'Saída para intervalo', cor: 'orange' },
        { tipo: 'RETORNO_INTERVALO', label: 'Retorno', cor: 'blue' },
        { tipo: 'SAIDA_FINAL', label: 'Saída final', cor: 'red' },
      ],
    },
    '/api/ponto/inclusoes': [{ data: '21/12/2026', hora: '09:00', tipoLabel: 'Entrada', justificativa: 'Esqueci de marcar' }],
    '/api/dashboard/funcionario': {
      horasSemana: 8, horasMes: 40, horasExtras: 1, saldoFormatado: '-1h', saldoBancoHoras: -1,
      dentroDoTrabalho: true, horasPorDia: [{ dia: '21/12', horas: 8 }], historicoRecente: registros,
    },
    '/api/ponto/resumo': {
      nomeFuncionario: NOME, turno: 'Comercial', cargaHorariaSemanal: 40,
      totalHoras: 40, horasExtras: 2, saldoBancoHoras: -1, registros,
    },
    '/api/funcionarios': [pessoa, { ...pessoa, id: 2, matricula: 'M002', nome: 'João Teste', estabelecimentoId: null, cpfMascarado: null }],
    '/api/recuperacao-senha/pendentes': [{ id: 7, funcionarioId: 2, nome: 'João Teste', login: 'M002', perfil: 'FUNCIONARIO', solicitadoEm: '2026-12-21T09:00:00' }],
    '/api/contas': [
      { id: 8, login: 'admin', perfilLabel: 'Administrador', ativo: true, propria: true },
      { id: 9, login: 'outra', perfilLabel: 'Administrador', ativo: false },
    ],
    '/api/ponto/tratamentos/marcacoes': [
      { origem: 'REP', id: 1, horaMarcacao: '2026-12-21T09:00:00', tipoLabel: 'Entrada' },
      { origem: 'INCLUSAO', id: 2, horaMarcacao: '2026-12-21T12:00:00', tipoLabel: 'Saída', desconsiderada: true, motivoDaDesconsideracao: 'Marcação em duplicidade' },
    ],
  };
  await page.route('**/api/**', route => {
    const corpo = respostas[new URL(route.request().url()).pathname];
    if (!corpo) return route.fallback();
    return route.fulfill({ json: corpo, headers: Array.isArray(corpo) ? { 'X-Total-Count': String(corpo.length) } : {} });
  });
  await page.reload();
}

async function teclar(page, alvo, tecla = 'Enter') {
  await alvo.focus();
  await expect(alvo).toBeFocused();
  await page.keyboard.press(tecla);
}

for (const perfil of Object.keys(TELAS)) {
  test(`axe sem violação séria ou crítica nas telas de ${perfil}`, async ({ page }, info) => {
    test.skip(info.project.name !== 'sem-csp', SO_AXE);
    test.setTimeout(180000);
    await page.emulateMedia({ reducedMotion: 'reduce' });
    await abrir(page, perfil);
    const achados = [];
    for (const tela of TELAS[perfil]) {
      await abrirTela(page, tela, perfil);
      await page.waitForLoadState('networkidle');
      await expect(page.locator('h1:visible')).toHaveCount(1);
      achados.push(...await nasDuasLarguras(page, `${perfil}/${tela}`));
    }
    await page.setViewportSize({ width: 390, height: 900 });
    await page.locator('#sidebarToggle').click();
    achados.push(...await violacoesGraves(page, `${perfil}/menu aberto`));
    expect(achados).toEqual([]);
  });
}

test('axe sem violação nos painéis extras, erros e diálogo', async ({ page }, info) => {
  test.skip(info.project.name !== 'sem-csp', SO_AXE);
  test.setTimeout(120000);
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.goto('/esqueci-senha.html');
  await page.locator('#esqueciBtn').click();
  const achados = await nasDuasLarguras(page, 'esqueci a senha');

  await abrir(page, 'ADMIN');
  await enriquecer(page);
  await abrirTela(page, 'relatorio', 'ADMIN');
  achados.push(...await nasDuasLarguras(page, 'relatório com selos'));

  await page.locator('[data-view="ponto"]').click();
  await expect(page.locator('#tableInclusoes')).toBeVisible();
  achados.push(...await nasDuasLarguras(page, 'tipos de marcação'));
  for (const cor of ['orange', 'blue', 'red']) {
    await page.locator(`.btn-tipo-${cor}`).click();
    await page.locator('#nomeLocalInput').fill('Portaria');
    await page.getByRole('button', { name: 'Prosseguir sem GPS' }).click();
    achados.push(...await nasDuasLarguras(page, `marcação ${cor}`));
    await page.locator('[data-acao="cancelarSelecao"]').click();
  }
  await page.locator('#btnAbrirInclusao').click();
  await page.locator('#btnEnviarInclusao').click();
  await page.locator('#btnAbrirPeriodo').click();
  await expect(page.locator('#periodoEscala')).toBeEnabled();
  achados.push(...await nasDuasLarguras(page, 'inclusão e período'));

  await abrirTela(page, 'funcionarios', 'ADMIN');
  await expect(page.locator('#tablePendencias tbody tr')).toHaveCount(1);
  await page.locator('#c-padrao-modo').selectOption('ciclo');
  await page.locator('#formCadastro [type=submit]').click();
  await page.locator('#tableFuncionarios [data-acao="editarFuncionario"]').first().click();
  achados.push(...await nasDuasLarguras(page, 'funcionários com pendências'));
  await page.locator('#tableFuncionarios [data-acao="alternarAcesso"]').first().click();
  await expect(page.getByRole('dialog')).toBeVisible();
  achados.push(...await nasDuasLarguras(page, 'diálogo'));
  await page.keyboard.press('Escape');

  await abrirTela(page, 'tratamento', 'ADMIN');
  await page.locator('.tratamento-alvo').check();
  await page.locator('#tratamentoMotivo').fill('Marcação feita em duplicidade');
  await page.locator('#formTratamento [type=submit]').click();
  await expect(page.locator('#tratamentoPrevia')).toBeVisible();
  achados.push(...await nasDuasLarguras(page, 'prévia do tratamento'));
  await page.locator('#btnMaisLinhaDeTratamento').click();
  achados.push(...await nasDuasLarguras(page, 'linha do tratamento'));

  await abrirTela(page, 'ferias', 'ADMIN');
  await page.getByRole('button', { name: /Cancelar período/ }).click();
  achados.push(...await nasDuasLarguras(page, 'cancelamento de férias'));
  expect(achados).toEqual([]);
});

test('campos, botões, tabelas e regiões têm nome mesmo escondidos', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'ADMIN');
  await expect(page.getByRole('complementary', { name: 'Menu lateral' })).toBeVisible();
  await expect(page.getByRole('navigation', { name: 'Principal' })).toBeVisible();
  await expect(page.getByRole('main', { name: 'Dashboard' })).toBeVisible();
  const faltas = await page.evaluate(() => {
    const lista = [];
    const todos = seletor => [...document.querySelectorAll(seletor)];
    todos('input, select, textarea').forEach(c => {
      if (!c.labels.length && !c.getAttribute('aria-label')) lista.push(`campo sem rótulo: ${c.id}`);
    });
    todos('label').forEach(l => { if (!l.control) lista.push(`rótulo solto: ${l.textContent}`); });
    todos('button').forEach(b => {
      if (!b.textContent.trim() && !b.getAttribute('aria-label')) lista.push(`botão sem nome: ${b.outerHTML}`);
    });
    todos('table').forEach(t => { if (!t.caption || !t.caption.textContent.trim()) lista.push(`sem caption: ${t.id}`); });
    todos('th').forEach(th => { if (th.scope !== 'col') lista.push(`sem scope: ${th.textContent}`); });
    todos('.ponto-msg[id$="Msg"]').forEach(m => {
      if (!['status', 'alert'].includes(m.getAttribute('role'))) lista.push(`mensagem muda: ${m.id}`);
    });
    todos('.view').forEach(v => {
      const primeiro = v.querySelector('h2, h3, h4, h5, h6');
      if (primeiro && primeiro.tagName !== 'H2') lista.push(`hierarquia: ${v.id}`);
    });
    todos('i.bi').forEach(i => { if (i.getAttribute('aria-hidden') !== 'true') lista.push(`ícone exposto: ${i.className}`); });
    todos('[tabindex]').forEach(e => { if (e.tabIndex > 0) lista.push(`tabindex positivo: ${e.id}`); });
    return lista;
  });
  expect(faltas).toEqual([]);
});

test('borda de campo, foco e placeholder têm o contraste mínimo', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await page.goto('/index.html');
  await page.keyboard.press('Tab');
  const medidas = await page.evaluate(() => {
    const rgb = c => c.match(/[\d.]+/g).slice(0, 3).map(Number);
    const luz = c => {
      const [r, g, b] = c.map(v => (v / 255 <= 0.04045 ? v / 255 / 12.92 : ((v / 255 + 0.055) / 1.055) ** 2.4));
      return 0.2126 * r + 0.7152 * g + 0.0722 * b;
    };
    const razao = (a, b) => (Math.max(luz(a), luz(b)) + 0.05) / (Math.min(luz(a), luz(b)) + 0.05);
    const painel = [26, 37, 55];
    const campo = document.getElementById('senha');
    const foco = getComputedStyle(document.activeElement);
    return {
      borda: razao(rgb(getComputedStyle(campo).borderTopColor), painel),
      foco: razao(rgb(foco.outlineColor), painel),
      placeholder: razao(rgb(getComputedStyle(campo, '::placeholder').color), painel),
    };
  });
  expect(medidas.borda).toBeGreaterThanOrEqual(3);
  expect(medidas.foco).toBeGreaterThanOrEqual(3);
  expect(medidas.placeholder).toBeGreaterThanOrEqual(4.5);
});

test('o atalho pula o menu e a troca de tela leva o foco ao título', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'FUNCIONARIO');
  await expect(page.locator('#f-saldo')).toHaveText('1h');
  await page.keyboard.press('Tab');
  const atalho = page.getByRole('link', { name: 'Ir para o conteúdo' });
  await expect(atalho).toBeFocused();
  await expect(atalho).toBeInViewport();
  await page.keyboard.press('Enter');
  await expect(page.locator('#pageTitle')).toBeFocused();

  await page.keyboard.press('Tab');
  await expect(page.getByRole('button', { name: /Saldo Banco/ })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('#pageTitle')).toHaveText('Banco de Horas');
  await expect(page.locator('#pageTitle')).toBeFocused();
  await expect(page.locator('[data-view="banco"]')).toHaveAttribute('aria-current', 'page');
  await expect(page.locator('[aria-current]')).toHaveCount(1);
  await expect(page).toHaveTitle('Banco de Horas — Registro de Ponto');
});

test('todo controle alcançado pelo Tab mostra o foco', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'ADMIN');
  await abrirTela(page, 'funcionarios', 'ADMIN');
  await expect(page.locator('#tableFuncionarios button').first()).toBeVisible();
  const semFoco = new Set();
  let vistos = 0;
  for (let i = 0; i < 40; i++) {
    await page.keyboard.press('Tab');
    const atual = await page.evaluate(() => {
      const el = document.activeElement;
      if (el === document.body) return null;
      const estilo = getComputedStyle(el);
      return {
        nome: el.id || el.getAttribute('aria-label') || el.textContent.trim(),
        visivel: estilo.outlineStyle !== 'none' && parseFloat(estilo.outlineWidth) >= 2,
      };
    });
    if (!atual) break;
    vistos++;
    if (!atual.visivel) semFoco.add(atual.nome);
  }
  expect(vistos).toBeGreaterThan(10);
  expect([...semFoco]).toEqual([]);
});

test('login só com teclado e erro ligado aos campos', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await page.route('**/api/auth/login', route => route.fulfill({ status: 401, body: 'Login ou senha incorretos.' }));
  await page.goto('/index.html');
  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  const login = page.getByLabel('Login / Matrícula');
  await expect(login).toBeFocused();
  await expect(login).toHaveAttribute('aria-invalid', 'true');
  await expect(login).toHaveAccessibleDescription('Preencha este campo.');
  await page.keyboard.type('conta-ficticia');
  await expect(login).not.toHaveAttribute('aria-invalid', 'true');
  await page.keyboard.press('Tab');
  await page.keyboard.type('senha-errada');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('alert')).toBeFocused();
  await expect(page.locator('#senha')).toHaveAttribute('aria-invalid', 'true');
  await expect(page.locator('#senha')).toHaveAccessibleDescription('Login ou senha incorretos.');
});

test('marcação de ponto só com teclado', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'FUNCIONARIO');
  await page.route('**/api/ponto/bater', route => route.fulfill({ body: 'Ponto registrado.' }));
  await teclar(page, page.locator('[data-view="ponto"]'));
  const entrada = page.getByRole('group', { name: 'Selecione o tipo de marcação:' }).getByRole('button', { name: 'Entrada' });
  await expect(entrada).toBeVisible();
  await page.keyboard.press('Tab');
  await expect(entrada).toBeFocused();
  await page.keyboard.press('Enter');
  const local = page.getByRole('textbox', { name: /Nome do Local/ });
  await expect(local).toBeFocused();

  await teclar(page, page.locator('[data-acao="cancelarSelecao"]'));
  await expect(entrada).toBeFocused();
  await page.keyboard.press('Enter');
  await page.keyboard.type('Portaria');
  await teclar(page, page.getByRole('button', { name: 'Prosseguir sem GPS' }));
  await expect(page.locator('#geoStatus')).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(page.getByRole('button', { name: 'Confirmar Registro' })).toBeFocused();
  await page.keyboard.press('Enter');
  await expect(page.locator('#pontoMsg')).toHaveText('Ponto registrado.');
  await expect(page.locator('#pontoMsg')).toHaveAttribute('role', 'status');
  await expect(page.locator('#statusBannerPonto')).toBeFocused();
});

test('cadastro de funcionário só com teclado, com erros ligados aos campos', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'ADMIN');
  let recusar = true;
  await page.route('**/api/funcionarios', route => {
    if (route.request().method() !== 'POST') return route.fallback();
    if (recusar) return route.fulfill({ status: 400, body: 'CPF inválido.' });
    return route.fulfill({ json: { id: 3, nome: 'Ana Teste' } });
  });
  await teclar(page, page.locator('[data-view="funcionarios"]'));
  const form = page.locator('#formCadastro');
  const enviar = form.getByRole('button', { name: 'Cadastrar Funcionário' });
  await teclar(page, enviar);
  const nome = form.getByLabel('Nome Completo');
  await expect(nome).toBeFocused();
  await expect(nome).toHaveAttribute('aria-invalid', 'true');
  await expect(nome).toHaveAccessibleDescription('Preencha este campo.');
  await expect(form.getByLabel('Estabelecimento (empregador)')).toHaveAccessibleDescription('Selecione uma opção.');

  await page.keyboard.type('Ana Teste');
  await page.keyboard.press('Tab');
  await page.keyboard.type('M003');
  await page.keyboard.press('Tab');
  await page.keyboard.type('52998224725');
  await page.keyboard.press('Tab');
  await page.keyboard.press('ArrowDown');
  await expect(page.locator('#c-estabelecimento')).toHaveValue('1');
  await teclar(page, enviar);
  const cpf = form.getByLabel('CPF');
  await expect(cpf).toHaveAttribute('aria-invalid', 'true');
  await expect(cpf).toHaveAccessibleDescription('CPF inválido.');
  await expect(enviar).toBeFocused();

  recusar = false;
  await page.keyboard.press('Enter');
  await expect(page.locator('#cadastroMsg')).toContainText('cadastrado com sucesso');
  await expect(form.locator('[aria-invalid]')).toHaveCount(0);
});

test('diálogo e edição devolvem o foco a quem abriu', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'ADMIN');
  await page.route('**/api/funcionarios/1/desativar', route => route.fulfill({ body: '' }));
  await abrirTela(page, 'funcionarios', 'ADMIN');
  const desativar = page.getByRole('button', { name: `Desativar ${NOME}` });
  await teclar(page, desativar);
  await expect(page.locator('#dialogoCancelar')).toBeFocused();
  await page.keyboard.press('Escape');
  await expect(desativar).toBeFocused();
  await page.keyboard.press('Enter');
  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(desativar).toBeFocused();

  const editar = page.getByRole('button', { name: `Editar ${NOME}` });
  await teclar(page, editar);
  await expect(page.locator('#e-nome')).toBeFocused();
  await teclar(page, page.locator('#btnCancelarEdicao'));
  await expect(editar).toBeFocused();
});

test('erro de validação é anunciado quando o foco já está no campo', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await page.goto('/index.html');
  const login = page.locator('#login');
  await login.focus();
  await page.keyboard.press('Enter');
  await expect(login).toBeFocused();
  await expect(page.getByRole('status')).toHaveText('Preencha este campo.');

  await abrir(page, 'ADMIN');
  await abrirTela(page, 'funcionarios', 'ADMIN');
  await page.locator('#c-nome').focus();
  await page.keyboard.press('Enter');
  await expect(page.locator('#anuncioTela')).toContainText('Preencha este campo.');
});

// Guarda todo elemento que recebe o foco, para flagrar idas e voltas durante um envio.
async function vigiarFoco(page) {
  await page.evaluate(() => {
    window.focosVistos = [];
    document.addEventListener('focusin', (e) => {
      window.focosVistos.push(e.target.id || e.target.textContent.trim());
    });
  });
  return () => page.evaluate(() => window.focosVistos);
}

test('o foco fica no botão durante o envio e o segundo envio é barrado', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'ADMIN');
  const envios = await segurarEnvios(page, '/api/ponto/bater');
  await abrirTela(page, 'ponto', 'ADMIN');
  await page.locator('#nomeLocalInput').fill('Portaria');
  await page.getByRole('button', { name: 'Prosseguir sem GPS' }).click();
  const confirmar = page.locator('#btnConfirmar');
  await confirmar.focus();
  const vistos = await vigiarFoco(page);
  await page.keyboard.press('Enter');
  await expect(confirmar).toHaveAttribute('aria-disabled', 'true');
  await expect(confirmar).toBeFocused();
  await page.keyboard.press('Enter');
  await envios.responder({ status: 400, body: 'Marcação recusada.' });
  await expect(page.locator('#pontoMsg')).toHaveText('Marcação recusada.');
  await expect(confirmar).toBeFocused();
  expect(envios.total).toBe(1);
  expect(await vistos()).toEqual([]);

  await page.keyboard.press('Enter');
  await envios.responder({ body: 'Ponto registrado.' });
  await expect(page.locator('#statusBannerPonto')).toBeFocused();
  expect(await vistos()).toEqual(['statusBannerPonto']);
});

// Segura cada envio até o teste liberar, para conferir a tela com o pedido em andamento.
async function segurarEnvios(page, caminho, metodo = 'POST') {
  const pendentes = [];
  const controle = { total: 0 };
  await page.route(url => url.pathname === caminho, async route => {
    if (route.request().method() !== metodo) return route.fallback();
    controle.total++;
    const resposta = await new Promise(r => pendentes.push(r));
    return route.fulfill(resposta);
  });
  controle.responder = async (resposta = { status: 400, body: 'Recusado no teste.' }) => {
    await expect.poll(() => pendentes.length).toBeGreaterThan(0);
    pendentes.shift()(resposta);
  };
  return controle;
}

async function esperarTravado(botao) {
  await expect(botao).toHaveAttribute('aria-disabled', 'true');
  expect(await botao.evaluate(b => b.disabled)).toBe(false);
  await expect(botao).toHaveCSS('opacity', '0.6');
  await expect(botao).toHaveCSS('cursor', 'not-allowed');
}

async function esperarLivre(botao) {
  await expect(botao).not.toHaveAttribute('aria-disabled');
  await expect(botao).toBeEnabled();
}

// Repete o envio por todos os caminhos enquanto o primeiro está em andamento.
async function insistirNoEnvio(page, botao, campo) {
  await page.keyboard.press('Enter');
  await page.keyboard.press('Space');
  await botao.evaluate(b => {
    b.click();
    if (b.form) b.form.requestSubmit();
  });
  if (campo) {
    await teclar(page, page.locator(campo));
    await botao.focus();
  }
}

async function preencher(page, valores) {
  for (const [seletor, valor] of Object.entries(valores)) await page.locator(seletor).fill(valor);
}

const ontem = () => new Date(Date.now() - 86400000).toISOString().slice(0, 10);

async function abrirPontoComInclusao(page) {
  await abrir(page, 'ADMIN');
  await enriquecer(page);
  await page.locator('[data-view="ponto"]').click();
}

const ENVIOS_DO_PAINEL = [
  {
    nome: 'inclusão de marcação', rota: '/api/ponto/inclusoes', botao: '#btnEnviarInclusao', campo: '#inclusaoData', msg: '#inclusaoMsg',
    preparar: async page => {
      await abrirPontoComInclusao(page);
      await page.locator('#btnAbrirInclusao').click();
      await preencher(page, { '#inclusaoData': ontem(), '.inclusao-hora': '09:00', '#inclusaoJustificativa': 'Esqueci de marcar' });
    },
  },
  {
    nome: 'declaração de período', rota: '/api/ponto/inclusoes/periodo', botao: '#btnDeclararPeriodo', campo: '#periodoInicio', msg: '#periodoMsg',
    preparar: async page => {
      await abrirPontoComInclusao(page);
      await page.locator('#btnAbrirPeriodo').click();
      await expect(page.locator('#periodoEscala')).toBeFocused();
      await preencher(page, { '#periodoInicio': ontem(), '#periodoFim': ontem(), '#periodoJustificativa': 'Trabalhei na escala' });
    },
  },
  {
    nome: 'compensação', tela: 'banco', rota: '/api/banco-horas/compensacao', botao: '#formCompensacao [type=submit]', campo: '#c-motivo', msg: '#compMsg',
    campos: { '#c-motivo': 'Consulta médica', '#c-data': '2026-12-21' },
  },
  {
    nome: 'edição de funcionário', tela: 'funcionarios', rota: '/api/funcionarios/1', metodo: 'PUT',
    botao: '#formEdicaoFuncionario [type=submit]', campo: '#e-nome', msg: '#edicaoMsg',
    antes: page => page.locator('#tableFuncionarios [data-acao="editarFuncionario"]').first().click(),
    campos: { '#e-nome': 'Maria Teste' },
  },
  {
    nome: 'vínculo em lote', rota: '/api/funcionarios/estabelecimento', metodo: 'PATCH', botao: '#btnVincularLote', msg: '#loteMsg',
    preparar: async page => {
      await abrir(page, 'ADMIN');
      await enriquecer(page);
      await abrirTela(page, 'funcionarios', 'ADMIN');
      // renderPendencias limpa o style.display, mas a classe `oculto` segue escondendo o painel.
      await page.locator('#painelPendencias').evaluate(p => exibir(p, true));
      await page.locator('.pendencia-check').check();
      await page.locator('#lote-estabelecimento').selectOption('1');
    },
  },
  {
    nome: 'estabelecimento', tela: 'estabelecimentos', rota: '/api/estabelecimentos', botao: '#btnSalvarEstab', campo: '#est-nome', msg: '#estabMsg',
    campos: { '#est-nome': 'Filial', '#est-documento': '12345678000199' },
  },
  {
    nome: 'feriado', tela: 'feriados', rota: '/api/feriados', botao: '#btnSalvarFeriado', campo: '#fer-nome', msg: '#feriadoMsg',
    campos: { '#fer-data': '2026-12-31', '#fer-nome': 'Recesso' },
  },
  {
    nome: 'cargo', tela: 'cargos', rota: '/api/cargos', botao: '#btnSalvarCargo', msg: '#cargoMsg',
    antes: page => page.locator('#cargo-grupo').selectOption('ATEND'),
  },
  {
    nome: 'escala', tela: 'escalas', rota: '/api/escalas', botao: '#btnSalvarEscala', campo: '#esc-nome', msg: '#escalaMsg',
    campos: { '#esc-nome': 'Comercial', '#esc-entrada': '08:00', '#esc-saida-intervalo': '12:00', '#esc-retorno': '13:00', '#esc-saida': '17:00' },
  },
  {
    nome: 'férias', tela: 'ferias', rota: '/api/ferias', botao: '#formFerias [type=submit]', campo: '#feriasInicio', msg: '#feriasMsg',
    campos: { '#feriasInicio': '2099-01-05', '#feriasFim': '2099-01-20' },
  },
  {
    nome: 'cancelamento de férias', rota: '/api/ferias/4/cancelamento', botao: '#formCancelarFerias [type=submit]', campo: '#feriasEfetivo', msg: '#feriasMsg',
    preparar: async page => {
      await abrir(page, 'ADMIN');
      await page.route(url => url.pathname === '/api/ferias', route =>
        route.fulfill({ json: [{ id: 4, inicio: '2099-01-05', fim: '2099-01-20', canceladaDesde: null }] }));
      await page.locator('[data-view="ferias"]').click();
      await page.locator('#feriasFuncionario').selectOption('1');
      await page.getByRole('button', { name: /Cancelar período/ }).click();
    },
  },
  {
    nome: 'espelho', tela: 'relatorio', rota: '/api/espelho', metodo: 'GET', botao: '#espelho-baixar', campo: '#espelho-matricula', msg: '#espelhoMsg',
  },
  {
    nome: 'consulta do auditor', perfil: 'AUDITOR', tela: 'home', rota: '/api/auditoria/marcacoes', metodo: 'GET',
    botao: '#btnConsultarAuditoria', campo: '#aud-inicio', msg: '#audMsg',
  },
  {
    nome: 'espelho do auditor', perfil: 'AUDITOR', tela: 'home', rota: '/api/espelho', metodo: 'GET',
    botao: '#btnEspelhoAuditoria', msg: '#audEspelhoMsg',
  },
];

for (const envio of ENVIOS_DO_PAINEL) {
  test(`envio de ${envio.nome} mantém o foco no botão e não duplica`, async ({ page }, info) => {
    test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
    if (envio.preparar) {
      await envio.preparar(page);
    } else {
      const perfil = envio.perfil || 'ADMIN';
      await abrir(page, perfil);
      await abrirTela(page, envio.tela, perfil);
      if (envio.antes) await envio.antes(page);
      await preencher(page, envio.campos || {});
    }
    const envios = await segurarEnvios(page, envio.rota, envio.metodo);
    const botao = page.locator(envio.botao);
    const msg = page.locator(envio.msg);

    await botao.focus();
    const vistos = await vigiarFoco(page);
    await page.keyboard.press('Enter');
    await esperarTravado(botao);
    await expect(botao).toBeFocused();
    await envios.responder();
    await expect(msg).toContainText('Recusado no teste.');
    await esperarLivre(botao);
    await expect(botao).toBeFocused();
    expect(await vistos()).toEqual([]);

    // O segundo pedido sai pelo Enter no campo, o que prova que esse caminho envia de fato.
    await teclar(page, envio.campo ? page.locator(envio.campo) : botao);
    await esperarTravado(botao);
    await botao.focus();
    await insistirNoEnvio(page, botao, envio.campo);
    await envios.responder();
    await esperarLivre(botao);
    expect(envios.total).toBe(2);
  });
}

test('tratamento em gravação mantém o foco e não duplica', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'ADMIN');
  const envios = await segurarEnvios(page, '/api/ponto/tratamentos');
  await abrirTela(page, 'tratamento', 'ADMIN');
  expect(await page.locator('#tratamentoLimparSelecao').evaluate(b => b.disabled)).toBe(true);
  expect(await page.locator('#tratamentoAnterior').evaluate(b => b.disabled)).toBe(true);
  await page.locator('.tratamento-alvo').check();
  await page.locator('#tratamentoMotivo').fill('Marcação feita em duplicidade');
  await teclar(page, page.locator('#formTratamento [type=submit]'));
  const botao = page.locator('#btnConfirmarTratamento');
  await expect(botao).toBeFocused();
  await page.keyboard.press('Enter');
  await esperarTravado(botao);
  await expect(botao).toBeFocused();
  await insistirNoEnvio(page, botao);
  await page.evaluate(() => { confirmarTratamento(); });
  await envios.responder();
  await expect(page.locator('#tratamentoMsg')).toContainText('Recusado no teste.');
  await expect(botao).not.toHaveAttribute('aria-disabled');
  await expect(page.locator('#formTratamento [type=submit]')).toBeFocused();
  expect(envios.total).toBe(1);
});

test('duranteEnvio trava sem tirar o foco e respeita o botão desabilitado', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'ADMIN');
  await abrirTela(page, 'funcionarios', 'ADMIN');
  const botao = page.locator('[data-acao="carregarFuncionarios"]');
  await botao.focus();
  await botao.evaluate(b => {
    window.chamadas = 0;
    const acao = () => { window.chamadas++; return new Promise(r => { window.concluir = r; }); };
    window.disparar = () => duranteEnvio(b, 'Enviando…', acao);
    window.disparar();
    window.disparar();
  });
  await esperarTravado(botao);
  await expect(botao).toBeFocused();
  await expect(botao).toHaveText('Enviando…');
  await page.evaluate(() => window.concluir());
  await esperarLivre(botao);
  await botao.evaluate(b => { b.disabled = true; window.disparar(); });
  expect(await page.evaluate(() => window.chamadas)).toBe(1);
});

test('controles indisponíveis continuam desabilitados de verdade', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  const desabilitado = seletor => page.locator(seletor).evaluate(el => el.disabled);
  await abrir(page, 'AUDITOR');
  await expect(page.getByRole('button', { name: /Escolher/ })).toBeVisible();
  expect(await desabilitado('#btnConsultarAuditoria')).toBe(true);
  await abrirTela(page, 'home', 'AUDITOR');
  expect(await desabilitado('#audPaginacao button[data-ir="1"]')).toBe(true);

  await abrir(page, 'RH');
  await abrirTela(page, 'funcionarios', 'RH');
  await page.locator('#tableFuncionarios [data-acao="editarFuncionario"]').first().click();
  expect(await desabilitado('#e-cpf')).toBe(true);
});

const ENVIOS_DE_ACESSO = [
  { pagina: '/index.html', rota: '/api/auth/login', botao: '#loginBtn', campo: '#senha', msg: '#loginError',
    campos: { '#login': 'conta-ficticia', '#senha': 'senha-ficticia' } },
  { pagina: '/esqueci-senha.html', rota: '/api/auth/esqueci-senha', botao: '#esqueciBtn', campo: '#login', msg: '#esqueciMsg',
    campos: { '#login': 'conta-ficticia' } },
  { pagina: '/trocar-senha.html', rota: '/api/auth/trocar-senha', botao: '#trocaBtn', campo: '#confirmacao', msg: '#trocaMsg', sessao: true,
    campos: { '#senhaAtual': 'senha-ficticia', '#confirmacao': 'outra-senha-ficticia', '#novaSenha': 'outra-senha-ficticia' } },
];

for (const envio of ENVIOS_DE_ACESSO) {
  test(`envio em ${envio.pagina} mantém o foco e o bloqueio por tentativas`, async ({ page }, info) => {
    test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
    if (envio.sessao) await abrir(page, 'FUNCIONARIO');
    const envios = await segurarEnvios(page, envio.rota);
    await page.goto(envio.pagina);
    await preencher(page, envio.campos);
    const botao = page.locator(envio.botao);

    await teclar(page, botao);
    await esperarTravado(botao);
    await expect(botao).toBeFocused();
    await insistirNoEnvio(page, botao, envio.campo);
    await envios.responder();
    await expect(page.locator(envio.msg)).toBeFocused();
    await esperarLivre(botao);
    expect(envios.total).toBe(1);

    await teclar(page, page.locator(envio.campo));
    await esperarTravado(botao);
    await envios.responder({ status: 429, headers: { 'Retry-After': '60' }, body: '' });
    await expect(botao).toContainText('Aguarde');
    await expect(botao).not.toHaveAttribute('aria-disabled');
    expect(await botao.evaluate(b => b.disabled)).toBe(true);
    await botao.evaluate(b => b.form.requestSubmit());
    expect(envios.total).toBe(2);
  });
}

test('a confirmação de "esqueci minha senha" é anunciada uma vez por pedido', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  const texto = 'Pedido registrado. Se o login estiver cadastrado, o RH verá o pedido no painel.';
  await page.route('**/api/auth/esqueci-senha', route => route.fulfill({ body: texto }));
  await page.goto('/esqueci-senha.html');
  // A região precisa existir antes do envio para o leitor de tela acompanhar a mudança.
  const regiao = page.getByRole('status');
  await expect(regiao).toHaveAttribute('id', 'anuncioTela');
  await page.evaluate(() => {
    window.anuncios = [];
    new MutationObserver(mudancas => {
      mudancas.forEach(m => m.addedNodes.forEach(n => window.anuncios.push(n.textContent)));
    }).observe(document.getElementById('anuncioTela'), { childList: true });
  });
  const anuncios = () => page.evaluate(() => window.anuncios);
  const campo = page.locator('#login');
  const botao = page.locator('#esqueciBtn');
  const ok = page.locator('#esqueciOk');
  await campo.fill('conta-ficticia');

  await teclar(page, botao);
  await expect(ok).toBeVisible();
  await expect(ok).toHaveText(texto);
  await expect(regiao).toHaveText(texto);
  await expect(botao).toBeFocused();
  // Nenhuma outra região viva repete o mesmo texto.
  await expect(page.locator('[role="status"], [role="alert"], [aria-live]', { hasText: texto })).toHaveCount(1);
  expect(await anuncios()).toEqual([texto]);

  await teclar(page, campo);
  await expect.poll(anuncios).toEqual([texto, texto]);
  await expect(campo).toBeFocused();
});

for (const envio of ENVIOS_DE_ACESSO) {
  test(`o limite sem prazo em ${envio.pagina} leva o foco ao aviso`, async ({ page }, info) => {
    test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
    if (envio.sessao) await abrir(page, 'FUNCIONARIO');
    await page.route(`**${envio.rota}`, route => route.fulfill({ status: 429, body: '' }));
    await page.goto(envio.pagina);
    await preencher(page, envio.campos);
    await teclar(page, page.locator(envio.botao));
    const aviso = page.locator(envio.msg);
    await expect(aviso).toHaveText('Muitas tentativas em pouco tempo. Aguarde um instante e tente de novo.');
    await expect(aviso).toHaveAttribute('role', 'alert');
    await expect(aviso).toBeFocused();
  });
}

test('o bloqueio com prazo em "esqueci minha senha" leva o foco ao aviso', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await page.route('**/api/auth/esqueci-senha', route =>
    route.fulfill({ status: 429, headers: { 'Retry-After': '60' }, body: '' }));
  await page.goto('/esqueci-senha.html');
  await page.locator('#login').fill('conta-ficticia');
  await teclar(page, page.locator('#esqueciBtn'));
  const aviso = page.locator('#esqueciMsg');
  await expect(aviso).toContainText('Muitos pedidos saíram deste aparelho');
  await expect(aviso).toBeFocused();
  await page.reload();
  await expect(aviso).toBeFocused();
});

test('avisos da troca de senha saem por um só canal durante a digitação', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'FUNCIONARIO');
  await page.goto('/trocar-senha.html');
  await page.locator('#senhaAtual').fill('senha-ficticia');
  const nova = page.locator('#novaSenha');
  const confirmacao = page.locator('#confirmacao');

  await nova.focus();
  await page.keyboard.type('frase longa demais');
  await expect(page.locator('#forcaSenha')).toHaveAttribute('role', 'status');
  await expect(page.locator('#forcaSenha')).toContainText('Força: boa.');
  await expect(nova).toHaveAttribute('aria-describedby', 'regrasSenha');

  await confirmacao.focus();
  await expect(nova).toHaveAttribute('aria-describedby', 'regrasSenha forcaSenha');
  await page.keyboard.type('outra frase longa');
  await expect(page.locator('#conferencia')).toHaveAttribute('role', 'status');
  await expect(page.locator('#conferencia')).toHaveText('As senhas ainda não conferem.');
  await expect(confirmacao).not.toHaveAttribute('aria-describedby');

  await page.keyboard.press('Tab');
  await confirmacao.focus();
  await expect(confirmacao).toHaveAccessibleDescription('As senhas ainda não conferem.');

  // O erro do envio e o aviso ao vivo convivem na descrição do campo.
  await teclar(page, page.locator('#trocaBtn'));
  await expect(confirmacao).toHaveAccessibleDescription('As senhas novas não conferem. As senhas ainda não conferem.');
  await confirmacao.fill('frase longa demais');
  await expect(page.locator('#conferencia')).toHaveText('As senhas conferem.');
  await page.keyboard.press('Tab');
  await expect(confirmacao).toHaveAccessibleDescription('As senhas conferem.');
});

test('a senha provisória gerada recebe o foco e o devolve ao ser ocultada', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await abrir(page, 'ADMIN');
  const envios = await segurarEnvios(page, '/api/funcionarios');
  await abrirTela(page, 'funcionarios', 'ADMIN');
  await page.locator('#c-nome').fill('Ana Teste');
  await page.locator('#c-matricula').fill('M003');
  await page.locator('#c-cpf').fill('52998224725');
  await page.locator('#c-estabelecimento').selectOption('1');
  const enviar = page.locator('#formCadastro [type=submit]');
  await enviar.focus();
  const vistos = await vigiarFoco(page);
  await page.keyboard.press('Enter');
  await expect(enviar).toHaveAttribute('aria-disabled', 'true');
  await page.evaluate(() => document.getElementById('formCadastro').requestSubmit());
  await envios.responder({ json: { id: 3, nome: 'Ana Teste', senhaProvisoria: 'provisoria-ficticia' } });
  const copiar = page.locator('#btnCopiarSenha');
  await expect(copiar).toBeFocused();
  await expect(copiar).toHaveAccessibleDescription(/Senha provisória de Ana Teste: provisoria-ficticia Aparece só agora/);
  expect(envios.total).toBe(1);
  expect(await vistos()).toEqual(['btnCopiarSenha']);

  await page.keyboard.press('Tab');
  await page.keyboard.press('Enter');
  await expect(page.locator('#senhaGeradaBox')).toBeHidden();
  await expect(enviar).toBeFocused();
  await expect(page.locator('#anuncioTela')).toHaveText('Senha provisória oculta.');
});

test('movimento reduzido desliga as animações', async ({ page }, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await page.goto('/index.html');
  expect(await page.evaluate(() => document.getAnimations().length)).toBe(0);
  await abrir(page, 'ADMIN');
  expect(await page.evaluate(() => Chart.defaults.animation)).toBe(false);
  await expect(page.locator('#sidebar')).toHaveCSS('transition-duration', '0s');
});
