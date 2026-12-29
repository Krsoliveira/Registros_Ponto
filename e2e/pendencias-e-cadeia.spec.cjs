const { test, expect } = require('@playwright/test');

// Os dois elementos nascem com a classe "oculto" no HTML. Depois da #102, limpar o style.display
// deixou de bastar para mostrá-los.
const SO_UMA_VEZ = 'A exibição não depende da CSP.';
const SEDE = { id: 7, nome: 'Sede fictícia' };
const CPF_MASCARADO = '***.***.***-25';

function funcionario(id, nome, extra = {}) {
  return {
    id, nome, matricula: `M00${id}`, ativo: true, turno: 'Comercial', cargaHorariaSemanal: 40,
    primeiroDiaDeTrabalho: '2026-01-05', cargo: null, perfil: 'FUNCIONARIO', perfilLabel: 'Funcionário',
    cpfMascarado: CPF_MASCARADO, estabelecimentoId: SEDE.id, ...extra,
  };
}

// API fictícia com estado: o que a tela grava volta na próxima leitura.
async function abrir(page, perfil, funcionarios, cadeia = {}) {
  const estado = { funcionarios, gravacoes: [], consultasDaCadeia: [], cadeia, recusa: null };
  await page.addInitScript(perfilAtual => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({
      login: 'conta-ficticia', perfil: perfilAtual, nomeFuncionario: 'Conta fictícia', funcionarioId: null,
    }));
  }, perfil);
  await page.route('**/api/**', async route => {
    const pedido = route.request();
    const rota = new URL(pedido.url()).pathname;
    const json = (corpo, headers = {}) => route.fulfill({ json: corpo, headers });
    const lista = itens => json(itens, { 'X-Total-Count': String(itens.length) });

    if (pedido.method() !== 'GET') {
      const corpo = pedido.postDataJSON();
      estado.gravacoes.push({ metodo: pedido.method(), rota, corpo });
      if (estado.recusa) return route.fulfill({ status: 400, body: estado.recusa });
      if (pedido.method() === 'PATCH' && rota === '/api/funcionarios/estabelecimento') {
        const alvos = estado.funcionarios.filter(f => corpo.funcionarioIds.includes(f.id));
        alvos.forEach(f => { f.estabelecimentoId = corpo.estabelecimentoId; });
        return json(alvos);
      }
      const alvo = estado.funcionarios.find(f => rota === `/api/funcionarios/${f.id}`);
      if (pedido.method() === 'PUT' && alvo) {
        if (corpo.cpf) alvo.cpfMascarado = CPF_MASCARADO;
        if (corpo.estabelecimentoId) alvo.estabelecimentoId = corpo.estabelecimentoId;
        return json(alvo);
      }
    }

    switch (rota) {
      case '/api/permissoes/minhas':
        return json({ recursos: perfil === 'AUDITOR' ? [] : ['FUNCIONARIO_CRUD'] });
      case '/api/dashboard/admin':
        return json({
          totalFuncionarios: funcionarios.length, funcionariosComPontoAberto: 0, totalHorasSemana: 0,
          totalHorasMes: 0, horasPorDia: [], topHorasExtras: [], ultimosRegistros: [],
        });
      case '/api/estabelecimentos/opcoes':
        return json([SEDE]);
      case '/api/funcionarios':
        return lista(estado.funcionarios);
      case '/api/cargos':
      case '/api/contas':
      case '/api/recuperacao-senha/pendentes':
        return lista([]);
      case '/api/auditoria/funcionarios':
        return json({ itens: estado.funcionarios, pagina: 0, total: estado.funcionarios.length, totalPaginas: 1 });
      default:
        if (rota.endsWith('/verificacao-da-cadeia')) {
          estado.consultasDaCadeia.push(rota);
          if (estado.recusa) return route.fulfill({ status: 400, body: estado.recusa });
          return json(estado.cadeia);
        }
        return route.fulfill({ status: 404, body: 'Rota de teste não configurada.' });
    }
  });
  await page.goto('/dashboard.html');
  if (perfil === 'AUDITOR') {
    await expect(page.locator('#view-home-auditor')).toBeVisible();
  } else {
    await page.locator('[data-view="funcionarios"]').click();
    await expect(page.locator('#tableFuncionarios tbody')).toContainText(funcionarios[0].nome);
  }
  return estado;
}

test.beforeEach(({}, info) => {
  test.skip(info.project.name !== 'com-csp', SO_UMA_VEZ);
});

test('o painel de pendências fica escondido quando só há cadastros completos ou inativos', async ({ page }) => {
  await abrir(page, 'ADMIN', [
    funcionario(1, 'Pessoa completa'),
    funcionario(2, 'Pessoa inativa', { ativo: false, cpfMascarado: null }),
  ]);
  await expect(page.locator('#painelPendencias')).toBeHidden();
});

test('o painel de pendências aparece e vincula os selecionados em lote', async ({ page }) => {
  const estado = await abrir(page, 'ADMIN', [
    funcionario(1, 'Pessoa um', { estabelecimentoId: null }),
    funcionario(2, 'Pessoa dois', { estabelecimentoId: null }),
    funcionario(3, 'Pessoa três', { cpfMascarado: null }),
    funcionario(4, 'Pessoa completa'),
  ]);
  const painel = page.locator('#painelPendencias');
  const linhas = painel.locator('#tablePendencias tbody tr');
  await expect(painel).toBeVisible();
  await expect(painel).toContainText('Cadastros pendentes');
  await expect(page.locator('#pendenciasTotal')).toHaveText('3');
  await expect(linhas).toHaveCount(3);
  await expect(painel).not.toContainText('Pessoa completa');
  // Quem só deve o CPF não entra no lote.
  await expect(painel.locator('.pendencia-check')).toHaveCount(2);

  await page.locator('#btnVincularLote').click();
  await expect(page.locator('#loteMsg')).toHaveText('Selecione os funcionários e o estabelecimento.');
  expect(estado.gravacoes).toEqual([]);

  await page.locator('#pendenciasTodos').check();
  await expect(painel.locator('.pendencia-check:checked')).toHaveCount(2);
  await page.locator('#lote-estabelecimento').selectOption(String(SEDE.id));

  estado.recusa = 'Informe um estabelecimento ativo.';
  await page.locator('#btnVincularLote').click();
  await expect(page.locator('#loteMsg')).toHaveText('Informe um estabelecimento ativo.');
  await expect(page.locator('#btnVincularLote')).toBeEnabled();
  await expect(linhas).toHaveCount(3);

  estado.recusa = null;
  await page.locator('#btnVincularLote').click();
  await expect(page.locator('#loteMsg')).toHaveText('2 funcionário(s) vinculado(s).');
  expect(estado.gravacoes.at(-1)).toEqual({
    metodo: 'PATCH',
    rota: '/api/funcionarios/estabelecimento',
    corpo: { estabelecimentoId: SEDE.id, funcionarioIds: [1, 2] },
  });
  await expect(page.locator('#pendenciasTotal')).toHaveText('1');
  await expect(linhas).toHaveCount(1);
  await expect(linhas).toContainText('Pessoa três');
  await expect(painel).toBeVisible();
  await expect(page.locator('#tableFuncionarios tbody tr', { hasText: 'Pessoa um' })).toContainText(SEDE.nome);
});

test('"Completar" abre a edição e o painel some quando a última pendência é resolvida', async ({ page }) => {
  const estado = await abrir(page, 'ADMIN', [
    funcionario(1, 'Pessoa completa'),
    funcionario(2, 'Pessoa pendente', { cpfMascarado: null, estabelecimentoId: 99 }),
  ]);
  const painel = page.locator('#painelPendencias');
  const edicao = page.locator('#painelEdicaoFuncionario');
  await expect(painel).toBeVisible();
  await expect(painel.locator('tbody')).toContainText('CPF');
  await expect(painel.locator('tbody')).toContainText('Estabelecimento inativo');

  const completar = painel.locator('[data-acao="editarFuncionario"]');
  await expect(completar).toHaveText('Completar');
  await completar.click();
  await expect(edicao).toBeVisible();
  await expect(page.locator('#edicaoNome')).toHaveText('Pessoa pendente');
  await expect(page.locator('#e-estabelecimento')).toHaveValue('');

  await page.locator('#btnCancelarEdicao').click();
  await expect(edicao).toBeHidden();
  await completar.click();
  await expect(edicao).toBeVisible();

  await page.locator('#e-cpf').fill('52998224725');
  await page.locator('#e-estabelecimento').selectOption(String(SEDE.id));
  await page.locator('#formEdicaoFuncionario [type=submit]').click();

  await expect(edicao).toBeHidden();
  expect(estado.gravacoes).toEqual([{
    metodo: 'PUT',
    rota: '/api/funcionarios/2',
    corpo: { cpf: '529.982.247-25', estabelecimentoId: SEDE.id },
  }]);
  await expect(painel).toBeHidden();
  await expect(page.locator('#tableFuncionarios tbody tr', { hasText: 'Pessoa pendente' })).toContainText(SEDE.nome);
});

test('o auditor confere a cadeia do estabelecimento de quem escolheu', async ({ page }) => {
  const estado = await abrir(page, 'AUDITOR', [
    funcionario(1, 'Pessoa vinculada'),
    funcionario(2, 'Pessoa sem vínculo', { estabelecimentoId: null }),
  ], { valida: true, marcacoesVerificadas: 12, nsrDaDivergencia: null, motivo: null });
  const botao = page.locator('#btnCadeiaAuditoria');
  const mensagem = page.locator('#audCadeiaMsg');
  const escolher = id => page.locator(`[data-acao="auditoriaSelecionar"][data-id="${id}"]`).click();

  await expect(page.locator('[data-acao="auditoriaSelecionar"]')).toHaveCount(2);
  await expect(botao).toBeHidden();

  await escolher(1);
  await expect(botao).toBeVisible();
  await expect(botao).toContainText('Conferir a cadeia do estabelecimento');
  expect(estado.consultasDaCadeia).toEqual([]);

  await botao.click();
  await expect(mensagem).toHaveText('Cadeia íntegra: 12 marcação(ões) conferida(s).');
  expect(estado.consultasDaCadeia).toEqual([`/api/estabelecimentos/${SEDE.id}/verificacao-da-cadeia`]);

  estado.cadeia = {
    valida: false, marcacoesVerificadas: 4, nsrDaDivergencia: 5, motivo: 'NSR com lacuna: esperava 5.',
  };
  await botao.click();
  await expect(mensagem).toHaveText('Divergência a partir do NSR 5: NSR com lacuna: esperava 5.');

  estado.recusa = 'Estabelecimento não encontrado.';
  await botao.click();
  await expect(mensagem).toHaveText('Estabelecimento não encontrado.');

  await escolher(2);
  await expect(page.locator('#audAlvoNome')).toHaveText('Pessoa sem vínculo');
  await expect(botao).toBeHidden();
  await expect(mensagem).toHaveText('');

  await escolher(1);
  await expect(botao).toBeVisible();
});
