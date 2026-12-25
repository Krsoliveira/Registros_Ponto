const { test, expect } = require('@playwright/test');

test('renderizadores legados escapam campos de texto livre', async ({ page }) => {
  await page.addInitScript(() => {
    localStorage.setItem('token', 'sessao-ficticia');
    localStorage.setItem('user', JSON.stringify({ perfil: 'AUDITOR', login: 'conta-ficticia' }));
  });
  await page.route('**/api/**', route => route.fulfill({ status: 404, body: 'Sem dados de teste.' }));
  await page.goto('/dashboard.html');
  await expect.poll(() => page.evaluate(() => typeof linhaDeFuncionario)).toBe('function');

  const resultados = await page.evaluate(() => {
    const texto = 'Texto fictício "><img src=x onerror="window.__xss=1">';
    const exemplos = {
      funcionario: () => linhaDeFuncionario({
        id: 1, nome: texto, matricula: texto, turno: texto, perfilLabel: texto,
        cargaHorariaSemanal: 40, cargo: { id: 1, grupoNome: texto }, ativo: true,
      }),
      conta: () => linhaDeConta({ id: 1, login: texto, perfilLabel: texto, ativo: true }),
      escala: () => linhaDeEscala({
        id: 1, nome: texto, entrada: '08:00', saidaIntervalo: '12:00',
        retornoIntervalo: '13:00', saidaFinal: '17:00',
      }),
      estabelecimento: () => linhaDeEstabelecimento({
        id: 1, nome: texto, endereco: texto, documento: '00000000000000', ativo: true, nsrAtual: 0,
      }),
      feriado: () => linhaDeFeriado({ id: 1, nome: texto, data: '2026-01-01', tipo: 'FERIADO' }),
      local: () => celulaDeLocal(texto, -23, -46, false),
      justificativa: () => seloDeInclusao({ incluida: true, justificativa: texto }),
      motivo: () => seloDeDesconsiderada({ desconsiderada: true, motivoDaDesconsideracao: texto }),
    };
    return Object.entries(exemplos).map(([nome, renderizar]) => {
      const tabela = document.createElement(['local', 'justificativa', 'motivo'].includes(nome) ? 'div' : 'tbody');
      renderizarHtml(tabela, renderizar());
      return {
        nome,
        textoPresente: tabela.textContent.includes(texto),
        elementosInjetados: tabela.querySelectorAll('img, [onerror], [onload], script').length,
      };
    });
  });
  for (const resultado of resultados) {
    expect(resultado.elementosInjetados, resultado.nome).toBe(0);
    expect(resultado.textoPresente, resultado.nome).toBe(true);
  }
});
