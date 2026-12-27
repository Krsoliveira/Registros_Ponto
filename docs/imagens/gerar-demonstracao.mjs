// Capturas do frontend com respostas fictícias, sem conexão com ambientes reais.
// Execute na raiz com Node 24 e Microsoft Edge instalado.
import http from 'node:http';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';
import { spawn } from 'node:child_process';
import { execFileSync } from 'node:child_process';

const raiz = path.resolve('src/main/resources/static');
const saida = path.resolve('docs/imagens');
const edge = process.env.EDGE_PATH || 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe';
const mime = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.woff': 'font/woff', '.woff2': 'font/woff2', '.png': 'image/png', '.ico': 'image/x-icon' };
const servidor = http.createServer((req, res) => {
  const arquivo = path.resolve(raiz, '.' + new URL(req.url, 'http://localhost').pathname);
  if (!arquivo.startsWith(raiz + path.sep) || !fs.existsSync(arquivo) || !fs.statSync(arquivo).isFile()) {
    res.writeHead(404).end(); return;
  }
  res.setHeader('Content-Type', mime[path.extname(arquivo)] || 'application/octet-stream');
  fs.createReadStream(arquivo).pipe(res);
});

function dadosFicticios(perfil) {
  const nomes = { FUNCIONARIO: 'Pessoa Exemplo', RH: 'Equipe de demonstração', AUDITOR: 'Auditoria de demonstração' };
  localStorage.setItem('token', 'sessao-ficticia');
  localStorage.setItem('user', JSON.stringify({ login: 'demo', perfil, nomeFuncionario: nomes[perfil], matricula: perfil === 'FUNCIONARIO' ? 'DEMO01' : null, funcionarioId: perfil === 'FUNCIONARIO' ? 1 : null }));
  const hoje = new Date();
  const dia = n => { const d = new Date(hoje); d.setDate(d.getDate() - n); return `${d.getFullYear()}-${String(d.getMonth()+1).padStart(2,'0')}-${String(d.getDate()).padStart(2,'0')}`; };
  const pessoas = [{ id: 1, nome: 'Pessoa Exemplo', matricula: 'DEMO01', ativo: true, estabelecimentoId: 1 }, { id: 2, nome: 'Pessoa Modelo', matricula: 'DEMO02', ativo: true, estabelecimentoId: 1 }];
  const marcas = [
    { horaMarcacao: `${dia(1)}T08:00:00`, tipoLabel: 'Entrada', origem: 'ORIGINAL', desconsiderada: false },
    { horaMarcacao: `${dia(1)}T12:00:00`, tipoLabel: 'Saída para intervalo', origem: 'ORIGINAL', desconsiderada: true, motivoDaDesconsideracao: 'Marcação duplicada de demonstração' },
    { horaMarcacao: `${dia(1)}T12:05:00`, tipoLabel: 'Saída para intervalo', origem: 'INCLUSAO', desconsiderada: false },
    { horaMarcacao: `${dia(1)}T13:00:00`, tipoLabel: 'Retorno de intervalo', origem: 'ORIGINAL', desconsiderada: false },
    { horaMarcacao: `${dia(1)}T17:00:00`, tipoLabel: 'Saída final', origem: 'ORIGINAL', desconsiderada: false },
  ];
  const pagina = itens => ({ itens, pagina: 0, total: itens.length, totalPaginas: 1 });
  window.fetch = async (url) => {
    const rota = String(url).split('?')[0];
    let corpo = {};
    if (rota === '/api/permissoes/minhas') corpo = { recursos: perfil === 'RH' ? ['FUNCIONARIO_CRUD', 'TRATAR_MARCACAO'] : [] };
    else if (rota === '/api/ponto/tipos-disponiveis') corpo = { dentroDoTrabalho: false, turnoEncerrado: false, cadastroCompleto: true, tratamentoDeMarcacaoHabilitado: true, inclusaoDeMarcacaoHabilitada: true, diasDaJanelaDeInclusao: 30, estabelecimentoId: 1, tipos: [{ tipo: 'ENTRADA', label: 'Entrada', cor: 'entrada' }] };
    else if (rota === '/api/dashboard/funcionario') corpo = { horasSemana: 32, horasMes: 128, horasExtras: 2, saldoBancoHoras: 2, saldoFormatado: '2h00', dentroDoTrabalho: false, horasPorDia: [], historicoRecente: [] };
    else if (rota === '/api/ponto/bater') return new Response('Marcação registrada na demonstração.', { status: 200 });
    else if (rota === '/api/ponto/resumo') corpo = { nomeFuncionario: 'Pessoa Exemplo', turno: 'Comercial', cargaHorariaSemanal: 40, totalHoras: 8, horasExtras: 0, saldoBancoHoras: 0, registros: [{ data: dia(1), hora: '08:00', tipoMarcacao: 'ENTRADA', tipoLabel: 'Entrada', nomeLocal: 'Unidade de demonstração' }] };
    else if (rota === '/api/funcionarios') corpo = pessoas;
    else if (rota === '/api/ponto/tratamentos/marcacoes') corpo = marcas;
    else if (rota === '/api/auditoria/funcionarios') corpo = pagina(pessoas);
    else if (rota === '/api/auditoria/marcacoes') corpo = pagina(marcas.map((m, i) => ({ nsr: i + 1, instanteMarcacao: `${dia(1)}T${['08:00:00','12:00:00','12:05:00','13:00:00','17:00:00'][i]}-03:00`, tipoLabel: m.tipoLabel, desconsiderada: m.desconsiderada, motivoDaDesconsideracao: m.motivoDaDesconsideracao, nomeLocal: 'Unidade de demonstração', hash: 'abcdef0123456789'.repeat(4) })));
    else if (rota.endsWith('/verificacao-da-cadeia')) corpo = { valida: true, marcacoesVerificadas: 5 };
    else if (rota.includes('pendencias')) corpo = [];
    else return new Response('{}', { status: 404 });
    return new Response(JSON.stringify(corpo), { status: 200, headers: { 'Content-Type': 'application/json', 'X-Total-Count': String(pessoas.length) } });
  };
}

const pausa = ms => new Promise(r => setTimeout(r, ms));
async function conectar(url) {
  const ws = new WebSocket(url);
  await new Promise((resolve, reject) => { ws.onopen = resolve; ws.onerror = reject; });
  let id = 0; const pendentes = new Map();
  ws.onmessage = ({ data }) => { const m = JSON.parse(data); if (pendentes.has(m.id)) { const { resolve, reject } = pendentes.get(m.id); pendentes.delete(m.id); m.error ? reject(Error(m.error.message)) : resolve(m.result); } };
  return { chamar: (method, params = {}) => new Promise((resolve, reject) => { const n = ++id; const timer = setTimeout(() => { pendentes.delete(n); reject(Error(`Tempo esgotado em ${method}`)); }, 15000); pendentes.set(n, { resolve: x => { clearTimeout(timer); resolve(x); }, reject: x => { clearTimeout(timer); reject(x); } }); ws.send(JSON.stringify({ id: n, method, params })); }), fechar: () => ws.close() };
}

await new Promise(r => servidor.listen(0, '127.0.0.1', r));
const perfilTemp = fs.mkdtempSync(path.join(os.tmpdir(), 'ponto-demo-'));
const quadros = fs.mkdtempSync(path.join(os.tmpdir(), 'ponto-quadros-'));
const navegador = spawn(edge, ['--headless=new', '--disable-gpu', '--no-first-run', '--no-default-browser-check', '--remote-debugging-port=0', `--user-data-dir=${perfilTemp}`, 'about:blank'], { windowsHide: true, stdio: 'ignore' });
try {
  let porta;
  for (let i = 0; i < 100; i++) {
    try { porta = Number(fs.readFileSync(path.join(perfilTemp, 'DevToolsActivePort'), 'utf8').split('\n')[0]); if (porta) break; } catch {}
    await pausa(200);
  }
  if (!porta) throw Error('Edge não iniciou.');
  const debug = `http://127.0.0.1:${porta}`;
  fs.mkdirSync(saida, { recursive: true });
  for (const [perfil, vista, arquivo] of [['FUNCIONARIO','ponto','funcionario.png'], ['RH','tratamento','rh.png'], ['AUDITOR','auditoria','auditor.png']]) {
    console.log(`Capturando ${perfil}`);
    const alvo = await (await fetch(`${debug}/json/new?about:blank`, { method: 'PUT' })).json();
    const c = await conectar(alvo.webSocketDebuggerUrl);
    await c.chamar('Page.enable');
    await c.chamar('Emulation.setDeviceMetricsOverride', { width: 1440, height: 1000, deviceScaleFactor: 1, mobile: false });
    await c.chamar('Page.addScriptToEvaluateOnNewDocument', { source: `(${dadosFicticios.toString()})(${JSON.stringify(perfil)})` });
    await c.chamar('Page.navigate', { url: `http://127.0.0.1:${servidor.address().port}/dashboard.html` });
    const avaliar = expression => c.chamar('Runtime.evaluate', { expression, awaitPromise: true, returnByValue: true });
    for (let i = 0; i < 60; i++) {
      const estado = await avaliar("document.readyState === 'complete' && document.getElementById('pageClock')?.textContent !== '--:--:--'");
      if (estado.result?.value) break;
      await pausa(200);
    }
    if (vista === 'auditoria') {
      await avaliar("auditoriaSelecionar(2); auditoriaConsultar(0)"); await pausa(500);
      await avaliar('auditoriaConferirCadeia()');
    } else {
      const resultado = await avaliar(`showView('${vista}', document.querySelector('[data-view=${vista}]'))`);
      if (resultado.exceptionDetails) throw Error(`Falha ao abrir ${vista}`);
      await pausa(700);
      if (vista === 'tratamento') { await avaliar("document.getElementById('tratamentoFuncionario').value='DEMO02'; carregarMarcacoesParaTratar()"); }
    }
    await avaliar('document.fonts.ready'); await pausa(400);
    const captura = await c.chamar('Page.captureScreenshot', { format: 'png' });
    fs.writeFileSync(path.join(saida, arquivo), Buffer.from(captura.data, 'base64'));
    if (perfil === 'FUNCIONARIO') {
      const salvarQuadro = async n => {
        const png = await c.chamar('Page.captureScreenshot', { format: 'png' });
        fs.writeFileSync(path.join(quadros, `${n}.png`), Buffer.from(png.data, 'base64'));
      };
      await salvarQuadro(1);
      await avaliar("selecionarTipo({tipo:'ENTRADA', label:'Entrada', cor:'entrada'}); prosseguirSemGeo(); document.getElementById('nomeLocalInput').value='Unidade de demonstração'; verificarPodeConfirmar()");
      await pausa(400); await salvarQuadro(2);
      await avaliar('confirmarPonto()'); await pausa(1800); await salvarQuadro(3);
      await avaliar("showView('relatorio', document.querySelector('[data-view=relatorio]'))");
      await pausa(700); await salvarQuadro(4);
    }
    c.fechar(); await fetch(`${debug}/json/close/${alvo.id}`);
  }
  execFileSync('java', [path.join(saida, 'GerarGifDemo.java'), quadros, path.join(saida, 'fluxo.gif')], { stdio: 'inherit' });
} finally {
  navegador.kill(); servidor.close();
  for (const n of [1, 2, 3, 4]) { const f = path.join(quadros, `${n}.png`); if (fs.existsSync(f)) fs.unlinkSync(f); }
  fs.rmdirSync(quadros);
}
