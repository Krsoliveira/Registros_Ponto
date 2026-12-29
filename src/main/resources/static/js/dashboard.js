// ============================================================
// Dashboard — Registro de Ponto
// ============================================================

let chartAdminInstance = null;
let chartFuncInstance = null;
let tipoSelecionado = null;
let geoCoords = null;
let relatorioDebounceTimer = null;
let recursosUsuario = [];

const PERFIL_LABELS = {
  ADMIN: 'Administrador',
  RH: 'RH / Gestão',
  FUNCIONARIO: 'Funcionário',
  AUDITOR: 'Auditor',
};

// ── CLIQUES E FORMULÁRIOS SEM MANIPULADOR INLINE (CSP, #102) ──
// Mostrar ou esconder: a classe "oculto" esconde, o style.display (que vale mais) mostra. Quem queria
// "voltar ao padrão" com style.display = '' passa por aqui, senão a classe continuaria escondendo.
function exibir(elemento, visivel) {
  elemento.classList.toggle('oculto', !visivel);
  elemento.style.display = '';
}

// Mensagem de resultado: troca só o estado (success ou error) e mantém as demais classes do elemento
// (margens, oculto). Antes, className = 'ponto-msg' apagava tudo; com o estilo inline isso não importava.
function definirMensagem(elemento, estado) {
  elemento.classList.remove('success', 'error');
  elemento.classList.add('ponto-msg');
  if (estado) elemento.classList.add(estado);
}

// Cada elemento com data-acao chama a função de mesmo nome (lista fechada: nada de eval nem window[nome]).
// O data-id, quando existe, vai como número.
const ACOES = {
  toggleSidebar: () => toggleSidebar(),
  logout: () => logout(),
  irParaBanco: () => showView('banco', document.querySelector('.nav-item[data-view=banco]')),
  confirmarPonto: () => confirmarPonto(),
  cancelarSelecao: () => cancelarSelecao(),
  alternarFormularioDeInclusao: () => alternarFormularioDeInclusao(),
  alternarFormularioDePeriodo: () => alternarFormularioDePeriodo(),
  adicionarLinhaDeInclusao: () => adicionarLinhaDeInclusao(),
  adicionarLinhaDeTratamento: () => adicionarLinhaDeTratamento(),
  confirmarTratamento: () => confirmarTratamento(),
  esconderPrevia: () => esconderPrevia(),
  carregarBancoHoras: () => carregarBancoHoras(),
  carregarFuncionarios: () => carregarFuncionarios(),
  carregarEstabelecimentos: () => carregarEstabelecimentos(),
  carregarIncompletas: () => carregarIncompletas(),
  carregarTabelaCargos: () => carregarTabelaCargos(),
  salvarPermissoesCrud: () => salvarPermissoesCrud(),
  prosseguirSemGeo: () => prosseguirSemGeo(),
  cancelarEdicaoDeCargo: () => cancelarEdicaoDeCargo(),
  editarCargo: (el) => editarCargo(Number(el.dataset.id)),
  alternarCargo: (el) => alternarCargo(Number(el.dataset.id)),
  excluirCargo: (el) => excluirCargo(Number(el.dataset.id)),
  solicitarGeolocalizacao: () => solicitarGeolocalizacao(),
  auditoriaSelecionar: (el) => auditoriaSelecionar(Number(el.dataset.id)),
  editarFuncionario: (el) => editarFuncionario(Number(el.dataset.id)),
  alternarAcesso: (el) => alternarAcesso(Number(el.dataset.id)),
  gerarSenhaDaLinha: (el) => gerarSenhaDaLinha(Number(el.dataset.id)),
  alternarConta: (el) => alternarConta(Number(el.dataset.id)),
  gerarSenhaDaConta: (el) => gerarSenhaDaConta(Number(el.dataset.id)),
  gerarSenhaDoPedido: (el) => gerarSenhaDoPedido(Number(el.dataset.funcionario)),
  dispensarPedidoDeSenha: (el) => dispensarPedidoDeSenha(Number(el.dataset.id)),
  editarEstabelecimento: (el) => editarEstabelecimento(Number(el.dataset.id)),
  alternarEstabelecimento: (el) => alternarEstabelecimento(Number(el.dataset.id)),
  carregarEscalas: () => carregarEscalas(),
  editarEscala: (el) => editarEscala(Number(el.dataset.id)),
  desativarEscala: (el) => desativarEscala(Number(el.dataset.id)),
  carregarFeriados: () => carregarFeriados(),
  removerFeriado: (el) => removerFeriado(Number(el.dataset.id)),
};

document.addEventListener('click', (evento) => {
  const navegacao = evento.target.closest('.nav-item[data-view]');
  if (navegacao) {
    evento.preventDefault();
    showView(navegacao.dataset.view, navegacao);
    return;
  }
  const alvo = evento.target.closest('[data-acao]');
  const acao = alvo && ACOES[alvo.dataset.acao];
  if (acao) acao(alvo);
});

document.addEventListener('DOMContentLoaded', () => {
  const formDeInclusao = document.getElementById('inclusaoForm');
  if (formDeInclusao) formDeInclusao.addEventListener('submit', enviarInclusao);
  const justificativa = document.getElementById('inclusaoJustificativa');
  if (justificativa) justificativa.addEventListener('input', atualizarContadorDaInclusao);
  const formDePeriodo = document.getElementById('periodoForm');
  if (formDePeriodo) formDePeriodo.addEventListener('submit', declararPeriodo);
});

// ── INIT ─────────────────────────────────────────────────────
document.addEventListener('DOMContentLoaded', async () => {
  const user = API.getUser();
  if (!user || !API.getToken()) {
    window.location.href = '/index.html';
    return;
  }

  await setupUI(user);
  sincronizarGaveta();
  startClock();
  setDefaultDate();

  if (user.perfil === 'AUDITOR') mostrarHomeDoAuditor();
  else if (user.perfil === 'ADMIN') loadAdminHome();
  else if (user.perfil === 'RH' && recursosUsuario.includes('FUNCIONARIO_CRUD')) {
    // RH com CRUD: mostra home admin-like se existir, senão funcionários
    const homeAdmin = document.getElementById('view-home-admin');
    if (homeAdmin && user.perfil === 'ADMIN') loadAdminHome();
    else loadFuncionarioHome();
  } else {
    loadFuncionarioHome();
  }
});

// ── CLOCK ────────────────────────────────────────────────────
function startClock() {
  function tick() {
    const now = new Date();
    const time = now.toLocaleTimeString('pt-BR');
    const date = now.toLocaleDateString('pt-BR', {
      weekday: 'long',
      day: 'numeric',
      month: 'long',
      year: 'numeric',
    });
    document.getElementById('pageClock').textContent = time;
    document.getElementById('pageDate').textContent = date;
    const pc = document.getElementById('pontoClock');
    if (pc) pc.textContent = time;
    const pd = document.getElementById('pontoDate');
    if (pd) pd.textContent = date;
  }
  tick();
  setInterval(tick, 1000);
}

function setDefaultDate() {
  const dataInput = document.getElementById('c-data');
  if (dataInput) dataInput.value = new Date().toISOString().split('T')[0];
}

// O auditor é somente leitura e não tem marcações próprias: a home dele é a tela de auditoria.
// Os demais itens do menu somem em setupUI.
function mostrarHomeDoAuditor() {
  document.querySelectorAll('.view').forEach((v) => (v.style.display = 'none'));
  document.getElementById('view-home-auditor').style.display = 'block';
  document.getElementById('pageTitle').textContent = 'Auditoria';
  Acessibilidade.telaAberta();
  auditoriaIniciar();
}

// ── AUDITORIA (AUDITOR) ──────────────────────────────────────
// Somente leitura. Cada consulta de marcações é registrada na trilha pelo servidor (fail-closed).
const AUDITORIA_TAMANHO_FUNCIONARIOS = 10;
const AUDITORIA_TAMANHO_MARCACOES = 20;
const AUDITORIA_DIAS_PADRAO = 30;
let auditoriaAlvo = null;
let auditoriaFuncionarios = [];
let auditoriaIniciada = false;

function dataLocalIso(data) {
  const p = (n) => String(n).padStart(2, '0');
  return `${data.getFullYear()}-${p(data.getMonth() + 1)}-${p(data.getDate())}`;
}

function auditoriaIniciar() {
  if (!auditoriaIniciada) {
    auditoriaIniciada = true;
    const hoje = new Date();
    const inicio = new Date(hoje.getTime() - AUDITORIA_DIAS_PADRAO * 86400000);
    document.getElementById('aud-inicio').value = dataLocalIso(inicio);
    document.getElementById('aud-fim').value = dataLocalIso(hoje);
    document
      .getElementById('formBuscaAuditoria')
      .addEventListener('submit', (e) => {
        e.preventDefault();
        auditoriaCarregarFuncionarios(0);
      });
    document
      .getElementById('formConsultaAuditoria')
      .addEventListener('submit', (e) => {
        e.preventDefault();
        auditoriaConsultar(0);
      });
    document
      .getElementById('btnCadeiaAuditoria')
      .addEventListener('click', auditoriaConferirCadeia);
  }
  auditoriaCarregarFuncionarios(0);
}

// "2026-11-21T09:30:15.123456-03:00" -> "21/11/2026 09:30:15 (UTC-03:00)"
function formatarInstanteComFuso(iso) {
  const m =
    /^(\d{4})-(\d{2})-(\d{2})T(\d{2}):(\d{2}):(\d{2})(?:\.\d+)?(Z|[+-]\d{2}:\d{2})$/.exec(
      iso || ''
    );
  if (!m) return iso || '--';
  const fuso = m[7] === 'Z' ? '+00:00' : m[7];
  return `${m[3]}/${m[2]}/${m[1]} ${m[4]}:${m[5]}:${m[6]} (UTC${fuso})`;
}

function auditoriaPaginacao(seletor, p, irPara) {
  const box = document.querySelector(seletor);
  if (!p || p.total === 0) {
    box.replaceChildren();
    return;
  }
  const anterior = p.pagina > 0;
  const proxima = p.pagina + 1 < p.totalPaginas;
  renderizarHtml(box, `Página ${p.pagina + 1} de ${p.totalPaginas} · ${p.total} no total
    <button type="button" class="btn-sm" data-ir="${p.pagina - 1}" ${anterior ? '' : 'disabled'}>Anterior</button>
    <button type="button" class="btn-sm" data-ir="${p.pagina + 1}" ${proxima ? '' : 'disabled'}>Próxima</button>`);
  box.querySelectorAll('button[data-ir]').forEach((b) =>
    b.addEventListener('click', () => irPara(parseInt(b.dataset.ir, 10)))
  );
}

async function auditoriaCarregarFuncionarios(pagina) {
  const busca = document.getElementById('aud-busca').value.trim();
  const tbody = document.querySelector('#tableAuditoriaFuncionarios tbody');
  tbody.replaceChildren(linhaDeEstado(2, 'carregando', 'Carregando funcionários…'));
  try {
    const res = await API.get(
      `/auditoria/funcionarios?pagina=${pagina}&tamanho=${AUDITORIA_TAMANHO_FUNCIONARIOS}` +
        (busca ? `&busca=${encodeURIComponent(busca)}` : '')
    );
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      tbody.replaceChildren(linhaDeEstado(2, falha.tipo, falha.texto, {
        rotulo: 'Tentar de novo',
        aoClicar: () => auditoriaCarregarFuncionarios(pagina),
      }));
      return;
    }
    const p = await res.json();
    auditoriaFuncionarios = p.itens;
    if (!p.itens.length) {
      const filtrado = !!busca;
      tbody.replaceChildren(linhaDeEstado(
        2,
        'vazio',
        filtrado ? 'Nenhum funcionário com essa busca.' : 'Nenhum funcionário para auditar.',
        filtrado
          ? {
              rotulo: 'Limpar busca',
              aoClicar: () => {
                document.getElementById('aud-busca').value = '';
                auditoriaCarregarFuncionarios(0);
              },
            }
          : null
      ));
      auditoriaPaginacao('#audFuncPaginacao', p, auditoriaCarregarFuncionarios);
      return;
    }
    renderizarHtml(tbody, p.itens
          .map(
            (f) => `
            <tr>
                <td><strong>${escapeHtml(f.nome)}</strong><br><small class="texto-suave">${escapeHtml(f.matricula)}${f.cpfMascarado ? ' · CPF ' + escapeHtml(f.cpfMascarado) : ''}${f.ativo ? '' : ' · inativo'}</small></td>
                <td><button type="button" class="btn-sm" data-acao="auditoriaSelecionar" data-id="${f.id}" aria-label="Escolher ${escapeHtml(f.nome)}">Escolher</button></td>
            </tr>`
          )
          .join(''));
    auditoriaPaginacao('#audFuncPaginacao', p, auditoriaCarregarFuncionarios);
  } catch (e) {
    console.error(e);
    tbody.replaceChildren(linhaDeEstado(2, 'erro', 'Erro de conexão. Tente de novo.'));
  }
}

// Escolher não consulta nada: a consulta (e o rastro) só acontece no botão Consultar.
function auditoriaSelecionar(id) {
  const f = auditoriaFuncionarios.find((x) => x.id === id);
  if (!f) return;
  auditoriaAlvo = f;
  document.getElementById('audAlvoNome').textContent = f.nome;
  document.getElementById('btnConsultarAuditoria').disabled = false;
  Acessibilidade.anunciar(`${f.nome} escolhido. A consulta está liberada.`);
  document.querySelector('#tableAuditoriaMarcacoes tbody').replaceChildren();
  document.getElementById('audPaginacao').replaceChildren();
  const msg = document.getElementById('audMsg');
  msg.textContent = '';
  definirMensagem(msg, '');
  document.getElementById('audCadeiaMsg').textContent = '';
  document.getElementById('btnCadeiaAuditoria').style.display =
    f.estabelecimentoId == null ? 'none' : '';
  exibir(document.getElementById('formEspelhoAuditoria'), true);
  const avisoEspelho = document.getElementById('audEspelhoMsg');
  avisoEspelho.textContent = '';
  definirMensagem(avisoEspelho, '');
  exibir(avisoEspelho, false);
}

async function auditoriaConsultar(pagina) {
  if (!auditoriaAlvo) return;
  const msg = document.getElementById('audMsg');
  const btn = document.getElementById('btnConsultarAuditoria');
  if (Acessibilidade.travado(btn)) return;
  const tbody = document.querySelector('#tableAuditoriaMarcacoes tbody');
  const inicio = document.getElementById('aud-inicio').value;
  const fim = document.getElementById('aud-fim').value;
  definirMensagem(msg, '');
  msg.textContent = 'Consultando...';
  Acessibilidade.travar(btn, true);
  try {
    const res = await API.get(
      `/auditoria/marcacoes?matricula=${encodeURIComponent(auditoriaAlvo.matricula)}` +
        `&inicio=${encodeURIComponent(inicio)}&fim=${encodeURIComponent(fim)}` +
        `&pagina=${pagina}&tamanho=${AUDITORIA_TAMANHO_MARCACOES}`
    );
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      tbody.replaceChildren(linhaDeEstado(5, falha.tipo, falha.texto));
      document.getElementById('audPaginacao').replaceChildren();
      msg.textContent = falha.texto;
      msg.classList.add('error');
      return;
    }
    const p = await res.json();
    renderizarHtml(tbody, p.itens.length
      ? p.itens
          .map(
            (m) => `
            <tr>
                <td>${m.nsr == null ? '--' : escapeHtml(String(m.nsr))}</td>
                <td>${riscada(m, escapeHtml(formatarInstanteComFuso(m.instanteMarcacao)))}</td>
                <td>${riscada(m, escapeHtml(m.tipoLabel))}${seloDeDesconsiderada(m)}</td>
                <td class="texto-suave fs-80">${celulaDeLocal(m.nomeLocal, m.latitude, m.longitude, false)}${avisoDaCoordenada(m.latitude, m.longitude)}</td>
                <td><code title="${escapeHtml(m.hash || '')}">${escapeHtml((m.hash || '').slice(0, 12))}${m.hash ? '…' : ''}</code></td>
            </tr>`
          )
          .join('')
      : '');
    if (!p.itens.length) {
      tbody.replaceChildren(linhaDeEstado(5, 'vazio', 'Nenhuma marcação no período. Ajuste as datas e consulte de novo.'));
    }
    auditoriaPaginacao('#audPaginacao', p, auditoriaConsultar);
    msg.textContent = `Consulta registrada na trilha (${new Date().toLocaleTimeString('pt-BR')}).`;
    msg.classList.add('success');
  } catch (e) {
    if (e.message !== 'Sessão expirada.') {
      msg.textContent = 'Erro de conexão.';
      msg.classList.add('error');
    }
  } finally {
    Acessibilidade.travar(btn, false);
  }
}

async function auditoriaConferirCadeia() {
  if (!auditoriaAlvo || auditoriaAlvo.estabelecimentoId == null) return;
  const msg = document.getElementById('audCadeiaMsg');
  definirMensagem(msg, '');
  msg.textContent = 'Conferindo...';
  const res = await API.get(
    `/estabelecimentos/${auditoriaAlvo.estabelecimentoId}/verificacao-da-cadeia`
  );
  if (!res.ok) {
    msg.textContent = (await res.text()) || 'Não foi possível conferir.';
    msg.classList.add('error');
    return;
  }
  const r = await res.json();
  if (r.valida) {
    msg.textContent = `Cadeia íntegra: ${r.marcacoesVerificadas} marcação(ões) conferida(s).`;
    msg.classList.add('success');
  } else {
    msg.textContent = `Divergência a partir do NSR ${r.nsrDaDivergencia}: ${r.motivo}`;
    msg.classList.add('error');
  }
}

// ── UI SETUP ─────────────────────────────────────────────────
async function setupUI(user) {
  const nome = user.nomeFuncionario || user.login;
  document.getElementById('userName').textContent = nome;
  document.getElementById('userRole').textContent =
    PERFIL_LABELS[user.perfil] || user.perfil;
  document.getElementById('userAvatar').textContent = nome
    .charAt(0)
    .toUpperCase();

  const isAdmin = user.perfil === 'ADMIN';
  const isAuditor = user.perfil === 'AUDITOR';
  // Quem marca ponto é quem tem funcionário vinculado, qualquer que seja o perfil de acesso (#124):
  // o RH que também é empregado precisa bater o próprio ponto. O servidor é a barreira real.
  const marcaPonto =
    !isAuditor && (user.perfil === 'FUNCIONARIO' || user.funcionarioId != null);

  // Só o administrador concede os perfis ADMIN, AUDITOR e RH (o servidor também recusa).
  if (!isAdmin) {
    document
      .querySelectorAll(
        ['#c-perfil', '#e-perfil']
          .flatMap((id) =>
            ['ADMIN', 'AUDITOR', 'RH'].map((p) => `${id} option[value=${p}]`)
          )
          .join(', ')
      )
      .forEach((o) => o.remove());
  }
  if (isAuditor) {
    document
      .querySelectorAll('[data-view=relatorio]')
      .forEach((el) => (el.style.display = 'none'));
    // A home do auditor é a tela de auditoria.
    const home = document.querySelector('[data-view=home] span');
    if (home) home.textContent = 'Auditoria';
  }

  document
    .querySelectorAll('.admin-only')
    .forEach((el) => exibir(el, isAdmin));
  document
    .querySelectorAll('.funcionario-only')
    .forEach((el) => exibir(el, marcaPonto));

  try {
    const res = await API.get('/permissoes/minhas');
    if (res.ok) {
      const data = await res.json();
      recursosUsuario = data.recursos || [];
    }
  } catch (e) {
    recursosUsuario = isAdmin ? ['FUNCIONARIO_CRUD'] : [];
  }

  await mostrarMenuDeTratamento();

  const podeCrud = recursosUsuario.includes('FUNCIONARIO_CRUD');
  document.querySelectorAll('.crud-funcionarios').forEach((el) => {
    if (el.classList.contains('nav-item')) {
      exibir(el, podeCrud);
    } else if (el.classList.contains('view')) {
      // views ficam hidden até showView
    } else {
      exibir(el, podeCrud);
    }
  });
  const menuFerias = document.querySelector('[data-view=ferias]');
  if (menuFerias) exibir(menuFerias, podeCrud && ['ADMIN', 'RH'].includes(user.perfil));
}

async function logout() {
  await API.sair();
  window.location.href = '/index.html';
}

function gavetaNoCelular() {
  return window.matchMedia('(max-width: 768px)').matches;
}

function sincronizarGaveta() {
  const gaveta = document.getElementById('sidebar');
  const principal = document.querySelector('.main-content');
  if (!gaveta || !principal) return;
  const aberta = gaveta.classList.contains('open');
  gaveta.inert = gavetaNoCelular() && !aberta;
  principal.inert = gavetaNoCelular() && aberta;
}

function itensDaGaveta() {
  const botao = document.getElementById('sidebarToggle');
  const dentro = [...document.querySelectorAll('#sidebar a[href], #sidebar button')].filter(
    (el) => el.getClientRects().length > 0
  );
  // A ordem segue o HTML: links e Sair, depois o botão que fecha a gaveta.
  return [...dentro, botao].filter((el) => el && el.getClientRects().length > 0);
}

function toggleSidebar(abrir) {
  const gaveta = document.getElementById('sidebar');
  const estavaAberta = gaveta.classList.contains('open');
  const aberta = typeof abrir === 'boolean' ? abrir : !estavaAberta;
  gaveta.classList.toggle('open', aberta);
  document.getElementById('sidebarOverlay').classList.toggle('active', aberta);
  const botao = document.getElementById('sidebarToggle');
  botao.setAttribute('aria-expanded', String(aberta));
  botao.setAttribute('aria-label', aberta ? 'Fechar menu' : 'Abrir menu');
  botao.querySelector('i').className = aberta ? 'bi bi-x-lg' : 'bi bi-list';
  sincronizarGaveta();
  if (!gavetaNoCelular() || aberta === estavaAberta) return;
  if (aberta) {
    const primeiro = itensDaGaveta().find((el) => el !== botao);
    (primeiro || botao).focus();
  } else {
    botao.focus();
  }
}

// No celular a gaveta cobre a tela: o foco fica nela, Esc fecha e escolher uma tela também (ver showView).
document.addEventListener('keydown', (e) => {
  const gaveta = document.getElementById('sidebar');
  if (!gaveta || !gavetaNoCelular() || !gaveta.classList.contains('open')) return;
  if (e.key === 'Escape') {
    toggleSidebar(false);
    return;
  }
  if (e.key !== 'Tab') return;
  const itens = itensDaGaveta();
  if (!itens.length) return;
  const atual = itens.indexOf(document.activeElement);
  if (e.shiftKey && atual <= 0) {
    e.preventDefault();
    itens[itens.length - 1].focus();
  } else if (!e.shiftKey && (atual === itens.length - 1 || atual === -1)) {
    e.preventDefault();
    itens[0].focus();
  }
});

window.addEventListener('resize', () => {
  if (!gavetaNoCelular()) toggleSidebar(false);
  sincronizarGaveta();
});

// ── VIEW ROUTING ─────────────────────────────────────────────
function showView(viewName, linkEl) {
  const user = API.getUser();
  document.querySelectorAll('.view').forEach((v) => (v.style.display = 'none'));
  document
    .querySelectorAll('.nav-item')
    .forEach((n) => n.classList.remove('active'));
  if (linkEl) linkEl.classList.add('active');

  const titles = {
    home: 'Dashboard',
    ponto: 'Bater Ponto',
    banco: 'Banco de Horas',
    funcionarios: 'Funcionários',
    cargos: 'Cargos',
    incompletas: 'Marcações incompletas',
    tratamento: 'Tratar marcações',
    estabelecimentos: 'Estabelecimentos',
    feriados: 'Feriados',
    escalas: 'Escalas',
    ferias: 'Férias',
    permissoes: 'Permissões',
    relatorio: 'Relatório',
  };
  document.getElementById('pageTitle').textContent =
    titles[viewName] || 'Dashboard';

  if (viewName === 'home') {
    if (user.perfil === 'AUDITOR') {
      mostrarHomeDoAuditor();
    } else if (user.perfil === 'ADMIN') {
      document.getElementById('view-home-admin').style.display = 'block';
      loadAdminHome();
    } else {
      document.getElementById('view-home-func').style.display = 'block';
      loadFuncionarioHome();
    }
  } else if (viewName === 'ponto') {
    document.getElementById('view-ponto').style.display = 'block';
    carregarTiposPonto();
  } else if (viewName === 'banco') {
    document.getElementById('view-banco').style.display = 'block';
    carregarBancoHoras();
  } else if (viewName === 'funcionarios') {
    document.getElementById('view-funcionarios').style.display = 'block';
    preencherSelectCargosFuncionario();
    carregarFuncionarios();
    carregarContas();
  } else if (viewName === 'incompletas') {
    document.getElementById('view-incompletas').style.display = 'block';
    carregarIncompletas();
  } else if (viewName === 'tratamento') {
    document.getElementById('view-tratamento').style.display = 'block';
    abrirTratamento();
  } else if (viewName === 'cargos') {
    document.getElementById('view-cargos').style.display = 'block';
    preencherGruposNoFormCargo();
    carregarTabelaCargos();
  } else if (viewName === 'estabelecimentos') {
    document.getElementById('view-estabelecimentos').style.display = 'block';
    carregarEstabelecimentos();
  } else if (viewName === 'escalas') {
    document.getElementById('view-escalas').style.display = 'block';
    abrirEscalas();
  } else if (viewName === 'ferias') {
    document.getElementById('view-ferias').style.display = 'block';
    abrirFerias();
  } else if (viewName === 'feriados') {
    document.getElementById('view-feriados').style.display = 'block';
    abrirFeriados();
  } else if (viewName === 'permissoes') {
    document.getElementById('view-permissoes').style.display = 'block';
    carregarPermissoesCrud();
  } else if (viewName === 'relatorio') {
    document.getElementById('view-relatorio').style.display = 'block';
    if (user.perfil !== 'ADMIN') {
      buscarRelatorio();
    } else {
      const m = document.getElementById('r-matricula');
      if (m && m.value.trim()) buscarRelatorio();
    }
  }

  // Escolher uma tela fecha a gaveta do celular (fechar explicitamente: toggle sem argumento reabriria).
  if (window.innerWidth <= 768) toggleSidebar(false);
  Acessibilidade.telaAberta();
  Acessibilidade.irParaOTitulo();
}

// ── ADMIN HOME ───────────────────────────────────────────────
async function loadAdminHome() {
  document.getElementById('view-home-admin').style.display = 'block';
  const estado = document.getElementById('estadoHomeAdmin');
  mostrarBloco(estado, 'carregando', 'Carregando o painel…');
  try {
    const res = await API.get('/dashboard/admin');
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      mostrarBloco(estado, falha.tipo, falha.texto, {
        rotulo: 'Tentar de novo',
        aoClicar: () => loadAdminHome(),
      });
      return;
    }
    estado.replaceChildren();
    const d = await res.json();
    document.getElementById('a-totalFunc').textContent = d.totalFuncionarios;
    document.getElementById('a-pontoAberto').textContent =
      d.funcionariosComPontoAberto;
    document.getElementById('a-horasSemana').textContent =
      d.totalHorasSemana.toFixed(1) + 'h';
    document.getElementById('a-horasMes').textContent =
      d.totalHorasMes.toFixed(1) + 'h';
    renderChartAdmin(d.horasPorDia);
    renderTopExtras(d.topHorasExtras);
    renderUltimosRegistros(d.ultimosRegistros);
  } catch (e) {
    console.error(e);
    mostrarBloco(estado, 'erro', 'Erro de conexão. Tente de novo.', {
      rotulo: 'Tentar de novo',
      aoClicar: () => loadAdminHome(),
    });
  }
}

function mostrarGraficoOuVazio(canvasId, vazioId, vazio) {
  const canvas = document.getElementById(canvasId);
  const aviso = document.getElementById(vazioId);
  canvas.classList.toggle('oculto', vazio);
  aviso.classList.toggle('oculto', !vazio);
}

function descreverGrafico(canvasId, titulo, dados) {
  const valores = dados.map((h) => `${h.dia}: ${h.horas} h`).join('; ');
  document.getElementById(canvasId).setAttribute('aria-label', `${titulo}. ${valores}.`);
}

function renderChartAdmin(dados) {
  if (graficoSemHoras(dados)) {
    if (chartAdminInstance) chartAdminInstance.destroy();
    chartAdminInstance = null;
    mostrarGraficoOuVazio('chartAdmin', 'vazioChartAdmin', true);
    return;
  }
  mostrarGraficoOuVazio('chartAdmin', 'vazioChartAdmin', false);
  descreverGrafico('chartAdmin', 'Horas da equipe nos últimos 7 dias', dados);
  const ctx = document.getElementById('chartAdmin').getContext('2d');
  if (chartAdminInstance) chartAdminInstance.destroy();
  chartAdminInstance = new Chart(ctx, {
    type: 'bar',
    data: {
      labels: dados.map((h) => h.dia),
      datasets: [
        {
          label: 'Horas',
          data: dados.map((h) => h.horas),
          backgroundColor: 'rgba(99,102,241,0.6)',
          borderColor: 'rgba(99,102,241,1)',
          borderWidth: 1,
          borderRadius: 6,
        },
      ],
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: { legend: { display: false } },
      scales: {
        x: {
          grid: { color: 'rgba(255,255,255,0.05)' },
          ticks: { color: '#94a3b8' },
        },
        y: {
          grid: { color: 'rgba(255,255,255,0.05)' },
          ticks: { color: '#94a3b8' },
          beginAtZero: true,
        },
      },
    },
  });
}

function renderTopExtras(lista) {
  const tbody = document.querySelector('#tableTopExtras tbody');
  const empty = document.getElementById('emptyTopExtras');
  if (!lista || !lista.length) {
    tbody.replaceChildren();
    empty.style.display = 'block';
    return;
  }
  empty.style.display = 'none';
  renderizarHtml(tbody, lista
    .map(
      (f) => `
        <tr>
            <td><strong>${escapeHtml(f.nome)}</strong><br><small class="texto-suave">${escapeHtml(f.matricula)}</small></td>
            <td>${f.totalHoras.toFixed(1)}h</td>
            <td class="texto-sucesso negrito">+${f.horasExtras.toFixed(1)}h</td>
        </tr>`
    )
    .join(''));
}

function renderUltimosRegistros(lista) {
  const tbody = document.querySelector('#tableUltimosRegistros tbody');
  const tipoColors = {
    ENTRADA: 'badge-in',
    SAIDA_INTERVALO: 'badge-out',
    RETORNO_INTERVALO: 'badge-blue',
    SAIDA_INTERMEDIARIA: 'badge-out',
    RETORNO_INTERMEDIARIO: 'badge-blue',
    SAIDA_FINAL: 'badge-out',
  };
  renderizarHtml(tbody, (lista || [])
    .map(
      (r) => `
        <tr>
            <td><strong>${escapeHtml(r.nomeFuncionario)}</strong><br><small class="texto-suave">${escapeHtml(r.matricula)}</small></td>
            <td><span class="badge ${tipoColors[r.tipo] || ''}">${escapeHtml(r.tipoLabel)}</span></td>
            <td>${escapeHtml(r.horario)}</td>
            <td class="texto-suave fs-80">${celulaDeLocal(r.nomeLocal, r.latitude, r.longitude, r.localizacaoRestrita)}</td>
        </tr>`
    )
    .join(''));
  if (!tbody.children.length) {
    tbody.replaceChildren(linhaDeEstado(4, 'vazio', 'Nenhum registro recente. As marcações da equipe aparecem aqui.'));
  }
}

// ── FUNCIONÁRIO HOME ─────────────────────────────────────────
async function loadFuncionarioHome() {
  document.getElementById('view-home-func').style.display = 'block';
  const estado = document.getElementById('estadoHomeFunc');
  mostrarBloco(estado, 'carregando', 'Carregando o painel…');
  try {
    const res = await API.get('/dashboard/funcionario');
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      mostrarBloco(estado, falha.tipo, falha.texto, {
        rotulo: 'Tentar de novo',
        aoClicar: () => loadFuncionarioHome(),
      });
      return;
    }
    estado.replaceChildren();
    const d = await res.json();
    document.getElementById('f-horasSemana').textContent =
      d.horasSemana.toFixed(1) + 'h';
    document.getElementById('f-horasMes').textContent =
      d.horasMes.toFixed(1) + 'h';
    document.getElementById('f-horasExtras').textContent =
      d.horasExtras > 0 ? '+' + d.horasExtras.toFixed(1) + 'h' : '0h';

    const saldoEl = document.getElementById('f-saldo');
    const saldoIcon = document.getElementById('saldoIcon');
    saldoEl.textContent = d.saldoFormatado;
    saldoEl.style.color =
      d.saldoBancoHoras >= 0 ? 'var(--success)' : 'var(--danger)';
    saldoIcon.className = `stat-icon ${d.saldoBancoHoras >= 0 ? 'green' : 'red'}`;

    setStatusBanner(
      d.dentroDoTrabalho,
      'statusBanner',
      'statusDot',
      'statusText'
    );
    renderChartFunc(d.horasPorDia);
    renderHistorico(d.historicoRecente);
    carregarPendenciasDeMarcacao('avisoPendenciasHome');
  } catch (e) {
    console.error(e);
    mostrarBloco(estado, 'erro', 'Erro de conexão. Tente de novo.', {
      rotulo: 'Tentar de novo',
      aoClicar: () => loadFuncionarioHome(),
    });
  }
}

// ── MARCAÇÃO INCOMPLETA (#127) ───────────────────────────────
// Só avisa: a marcação do dia nunca é bloqueada. O texto entra por textContent (nada de HTML).
function dataBr(iso) {
  const [ano, mes, dia] = String(iso).split('-');
  return `${dia}/${mes}/${ano}`;
}

function mostrarPendenciasDeMarcacao(idDoAviso, pendencias, nota) {
  const aviso = document.getElementById(idDoAviso);
  if (!aviso) return;
  aviso.replaceChildren();
  if (!pendencias || !pendencias.length) {
    aviso.style.display = 'none';
    return;
  }
  const titulo = document.createElement('strong');
  titulo.textContent =
    pendencias.length === 1
      ? 'Há uma marcação incompleta'
      : `Há ${pendencias.length} marcações incompletas`;
  const lista = document.createElement('ul');
  pendencias.forEach((p) => {
    const item = document.createElement('li');
    item.textContent = `${dataBr(p.dia)}: ${p.mensagem}`;
    lista.appendChild(item);
  });
  const explicacao = document.createElement('small');
  explicacao.textContent = nota;
  aviso.append(titulo, lista, explicacao);
  aviso.style.display = 'block';
}

// ── FERIADOS DO PERÍODO NO RELATÓRIO (#148) ─────────────────
// Só informa; a mensagem vem pronta do servidor e entra por textContent.
function mostrarFeriadosDoPeriodo(feriados) {
  const aviso = document.getElementById('avisoFeriadosRelatorio');
  if (!aviso) return;
  aviso.replaceChildren();
  if (!feriados || !feriados.length) {
    exibir(aviso, false);
    return;
  }
  const titulo = document.createElement('strong');
  titulo.textContent = 'Feriados e pontos facultativos no período';
  const lista = document.createElement('ul');
  feriados.forEach((f) => {
    const item = document.createElement('li');
    item.textContent = `${dataBr(f.dia)}: ${f.mensagem}`;
    lista.appendChild(item);
  });
  aviso.append(titulo, lista);
  exibir(aviso, true);
}

async function carregarPendenciasDeMarcacao(idDoAviso) {
  try {
    const res = await API.get('/ponto/pendencias');
    if (!res.ok) {
      mostrarPendenciasDeMarcacao(idDoAviso, [], '');
      const aviso = document.getElementById(idDoAviso);
      if (aviso) {
        aviso.dataset.estado = 'parcial';
        aviso.textContent = 'Parte dos dados não carregou: as marcações incompletas ficaram de fora. O restante da tela continua valendo.';
        aviso.style.display = 'block';
      }
      return;
    }
    mostrarPendenciasDeMarcacao(
      idDoAviso,
      await res.json(),
      'Esses trechos não entram no cálculo de horas enquanto estiverem incompletos. ' +
        'Você pode continuar marcando o ponto normalmente.'
    );
  } catch (e) {
    mostrarPendenciasDeMarcacao(idDoAviso, [], '');
  }
}

// ── INCLUSÃO DE MARCAÇÃO ESQUECIDA (passo de teste) ───────────
// Só aparece com a chave ligada no servidor. Quem decide e valida é o servidor; aqui só se ajuda a preencher.
const TIPOS_DE_INCLUSAO = [
  ['ENTRADA', 'Entrada'],
  ['SAIDA_INTERVALO', 'Saída Intervalo'],
  ['RETORNO_INTERVALO', 'Retorno Intervalo'],
  ['SAIDA_INTERMEDIARIA', 'Saída Intermediária'],
  ['RETORNO_INTERMEDIARIO', 'Retorno Intermediário'],
  ['SAIDA_FINAL', 'Saída Final'],
];
const MAXIMO_DE_LINHAS_DE_INCLUSAO = 6;
const MINIMO_DA_JUSTIFICATIVA = 10;

function prepararInclusaoDeMarcacao(habilitada, diasDaJanela, estabelecimentoId) {
  const bloco = document.getElementById('inclusaoBloco');
  if (!bloco) return;
  estabelecimentoDoFuncionario = estabelecimentoId == null ? null : estabelecimentoId;
  bloco.style.display = habilitada ? 'block' : 'none';
  if (!habilitada) return;
  const dias = diasDaJanela || 30;
  document.getElementById('inclusaoDias').textContent = dias;
  const hoje = new Date();
  const maisAntigo = new Date();
  maisAntigo.setDate(hoje.getDate() - dias);
  const campoData = document.getElementById('inclusaoData');
  campoData.max = dataLocalIso(hoje);
  campoData.min = dataLocalIso(maisAntigo);
  document.getElementById('periodoDias').textContent = dias;
  ['periodoInicio', 'periodoFim'].forEach((id) => {
    const campo = document.getElementById(id);
    campo.max = dataLocalIso(hoje);
    campo.min = dataLocalIso(maisAntigo);
  });
  carregarMinhasInclusoes();
}

function alternarFormularioDeInclusao() {
  const form = document.getElementById('inclusaoForm');
  const abrir = getComputedStyle(form).display === 'none';
  form.style.display = abrir ? 'block' : 'none';
  document.getElementById('btnAbrirInclusao').style.display = abrir
    ? 'none'
    : 'inline-flex';
  if (abrir) {
    document.getElementById('inclusaoLinhas').replaceChildren();
    adicionarLinhaDeInclusao();
    document.getElementById('inclusaoMsg').textContent = '';
    definirMensagem(document.getElementById('inclusaoMsg'), '');
    Acessibilidade.focar(document.getElementById('inclusaoData'));
  } else {
    Acessibilidade.focar(document.getElementById('btnAbrirInclusao'));
  }
}

function adicionarLinhaDeInclusao() {
  const linhas = document.getElementById('inclusaoLinhas');
  if (linhas.children.length >= MAXIMO_DE_LINHAS_DE_INCLUSAO) return;
  const linha = document.createElement('div');
  linha.className = 'inclusao-linha';
  const tipo = document.createElement('select');
  tipo.className = 'inclusao-tipo';
  tipo.setAttribute('aria-label', 'Tipo da marcação');
  TIPOS_DE_INCLUSAO.forEach(([valor, rotulo]) => {
    const opcao = document.createElement('option');
    opcao.value = valor;
    opcao.textContent = rotulo;
    tipo.appendChild(opcao);
  });
  const hora = document.createElement('input');
  hora.type = 'time';
  hora.className = 'inclusao-hora';
  hora.required = true;
  hora.setAttribute('aria-label', 'Horário da marcação');
  const remover = document.createElement('button');
  remover.type = 'button';
  remover.className = 'btn-cancelar inclusao-remover';
  remover.setAttribute('aria-label', 'Tirar esta marcação');
  renderizarHtml(remover, '<i class="bi bi-x-lg"></i>');
  remover.onclick = () => {
    if (linhas.children.length > 1) {
      linha.remove();
      atualizarBotaoDeMaisMarcacao();
      Acessibilidade.focar(document.getElementById('btnMaisUmaMarcacao'));
    }
    atualizarBotaoDeMaisMarcacao();
  };
  linha.append(tipo, hora, remover);
  linhas.appendChild(linha);
  atualizarBotaoDeMaisMarcacao();
  Acessibilidade.focar(tipo);
}

function atualizarBotaoDeMaisMarcacao() {
  document.getElementById('btnMaisUmaMarcacao').disabled =
    document.getElementById('inclusaoLinhas').children.length >=
    MAXIMO_DE_LINHAS_DE_INCLUSAO;
}

function atualizarContadorDaInclusao() {
  const tamanho = document
    .getElementById('inclusaoJustificativa')
    .value.trim().length;
  document.getElementById('inclusaoContador').textContent = `${tamanho}/500`;
}

function mostrarMensagemDeInclusao(texto, sucesso) {
  const msg = document.getElementById('inclusaoMsg');
  msg.textContent = texto;
  definirMensagem(msg, sucesso ? 'success' : 'error');
}

async function mensagemDeErro(res) {
  const texto = await res.text();
  try {
    const corpo = JSON.parse(texto);
    return corpo.detail || corpo.message || corpo.mensagem || texto;
  } catch (e) {
    return texto || 'Não foi possível incluir a marcação.';
  }
}

async function enviarInclusao(evento) {
  evento.preventDefault();
  if (Acessibilidade.travado(document.getElementById('btnEnviarInclusao'))) return false;
  const dia = document.getElementById('inclusaoData').value;
  const justificativa = document
    .getElementById('inclusaoJustificativa')
    .value.trim();
  if (justificativa.length < MINIMO_DA_JUSTIFICATIVA) {
    mostrarMensagemDeInclusao(
      `A justificativa precisa ter ao menos ${MINIMO_DA_JUSTIFICATIVA} caracteres.`,
      false
    );
    Acessibilidade.marcarErro(document.getElementById('inclusaoJustificativa'), document.getElementById('inclusaoMsg'));
    return false;
  }
  const marcacoes = [...document.querySelectorAll('.inclusao-linha')].map(
    (linha) => ({
      tipoMarcacao: linha.querySelector('.inclusao-tipo').value,
      dataHora: `${dia}T${linha.querySelector('.inclusao-hora').value}`,
    })
  );
  const botao = document.getElementById('btnEnviarInclusao');
  Acessibilidade.travar(botao, true);
  try {
    const res = await API.post('/ponto/inclusoes', { marcacoes, justificativa });
    if (!res.ok) {
      mostrarMensagemDeInclusao(await mensagemDeErro(res), false);
      return false;
    }
    document.getElementById('inclusaoJustificativa').value = '';
    atualizarContadorDaInclusao();
    alternarFormularioDeInclusao();
    mostrarMensagemDeInclusao(
      'Marcação incluída. Ela aparece identificada como "Incluída" e fica na trilha de auditoria.',
      true
    );
    carregarMinhasInclusoes();
    carregarPendenciasDeMarcacao('avisoPendenciasPonto');
    carregarTiposPonto();
  } catch (e) {
    mostrarMensagemDeInclusao('Erro de conexão.', false);
  } finally {
    Acessibilidade.travar(botao, false);
  }
  return false;
}

// ── DECLARAÇÃO DE PERÍODO EM ESCALA (#178) ───────────────────
// O servidor decide e valida tudo (escala do estabelecimento, janela, dias de trabalho). Aqui só se
// ajuda a preencher e se explica o resultado. Todo texto entra por textContent.
let estabelecimentoDoFuncionario = null;

function mostrarMensagemDoPeriodo(texto, estado) {
  const msg = document.getElementById('periodoMsg');
  msg.textContent = texto;
  definirMensagem(msg, estado);
}

function opcaoDeEscala(valor, texto) {
  const opcao = document.createElement('option');
  opcao.value = valor;
  opcao.textContent = texto;
  return opcao;
}

function alternarFormularioDePeriodo() {
  const form = document.getElementById('periodoForm');
  const abrir = form.classList.contains('oculto');
  exibir(form, abrir);
  exibir(document.getElementById('btnAbrirPeriodo'), !abrir);
  if (!abrir) {
    Acessibilidade.focar(document.getElementById('btnAbrirPeriodo'));
    return;
  }
  mostrarMensagemDoPeriodo('', '');
  const inicio = document.getElementById('periodoInicio');
  Acessibilidade.focar(inicio);
  carregarEscalasDoPeriodo().then(() => {
    if (document.activeElement === inicio) Acessibilidade.focar(document.getElementById('periodoEscala'));
  });
}

async function carregarEscalasDoPeriodo() {
  const select = document.getElementById('periodoEscala');
  const botao = document.getElementById('btnDeclararPeriodo');
  const semEscolha = (texto) => {
    select.replaceChildren(opcaoDeEscala('', texto));
    select.disabled = true;
    botao.disabled = true;
  };
  semEscolha('Carregando escalas…');
  if (estabelecimentoDoFuncionario == null) {
    semEscolha('Cadastro sem estabelecimento');
    mostrarMensagemDoPeriodo(
      'Seu cadastro ainda não tem estabelecimento. Procure o RH para completá-lo.',
      'error'
    );
    return;
  }
  try {
    const res = await API.get(`/escalas?estabelecimentoId=${estabelecimentoDoFuncionario}`);
    if (!res.ok) {
      semEscolha('Não foi possível carregar as escalas');
      mostrarMensagemDoPeriodo('Não foi possível carregar as escalas. Feche e abra de novo.', 'error');
      return;
    }
    const escalas = await res.json();
    if (!escalas.length) {
      semEscolha('O RH ainda não cadastrou uma escala');
      mostrarMensagemDoPeriodo('Não há escala cadastrada para o seu estabelecimento. Procure o RH.', 'warning');
      return;
    }
    select.replaceChildren(
      ...escalas.map((e) =>
        opcaoDeEscala(e.id, `${e.nome} (${horaCurta(e.entrada)}–${horaCurta(e.saidaFinal)})`)
      )
    );
    select.disabled = false;
    botao.disabled = false;
  } catch (e) {
    if (e.message === 'Sessão expirada.' || e.message === 'Senha provisória.') return;
    semEscolha('Erro de conexão');
    mostrarMensagemDoPeriodo('Erro de conexão ao carregar as escalas.', 'error');
  }
}

function horaCurta(valor) {
  return String(valor || '').slice(0, 5);
}

// O servidor responde 200 mesmo sem preencher dia nenhum (dia já marcado, horário da escala que
// ainda não passou). Sem dia declarado não é sucesso: é aviso, dizendo o motivo. Cada item de
// diasIgnorados já vem como "dd/MM/aaaa: motivo".
function resumoDoPeriodo(resultado) {
  const preenchidos = (resultado.diasPreenchidos || []).length;
  const pulados = resultado.diasIgnorados || [];
  const listaDePulados = pulados.length ? ` Pulados: ${pulados.join('; ')}.` : '';
  if (preenchidos) {
    return {
      estado: 'success',
      texto: `${preenchidos} dia(s) declarado(s), ${resultado.inclusoes} marcações incluídas.${listaDePulados}`,
    };
  }
  const aindaNaoPassou = pulados.some((p) => p.includes('ainda não passou'));
  const dica = aindaNaoPassou
    ? ' Um dia só pode ser declarado depois que o último horário da escala passar.'
    : ' O período só tem dias sem trabalho (fim de semana, feriado, antes do seu primeiro dia) ou dias que já têm marcação.';
  return { estado: 'warning', texto: `Nenhum dia foi declarado.${listaDePulados}${dica}` };
}

async function declararPeriodo(evento) {
  evento.preventDefault();
  if (Acessibilidade.travado(document.getElementById('btnDeclararPeriodo'))) return false;
  const justificativa = document.getElementById('periodoJustificativa').value.trim();
  if (justificativa.length < MINIMO_DA_JUSTIFICATIVA) {
    mostrarMensagemDoPeriodo(
      `A justificativa precisa ter ao menos ${MINIMO_DA_JUSTIFICATIVA} caracteres.`,
      'error'
    );
    Acessibilidade.marcarErro(document.getElementById('periodoJustificativa'), document.getElementById('periodoMsg'));
    return false;
  }
  const botao = document.getElementById('btnDeclararPeriodo');
  Acessibilidade.travar(botao, true);
  mostrarMensagemDoPeriodo('', '');
  try {
    const res = await API.post('/ponto/inclusoes/periodo', {
      escalaId: Number(document.getElementById('periodoEscala').value),
      inicio: document.getElementById('periodoInicio').value,
      fim: document.getElementById('periodoFim').value,
      justificativa,
    });
    if (!res.ok) {
      mostrarMensagemDoPeriodo(await mensagemDeErro(res), 'error');
      return false;
    }
    const resumo = resumoDoPeriodo(await res.json());
    mostrarMensagemDoPeriodo(resumo.texto, resumo.estado);
    if (resumo.estado === 'success') document.getElementById('periodoJustificativa').value = '';
    carregarMinhasInclusoes();
    carregarPendenciasDeMarcacao('avisoPendenciasPonto');
    carregarTiposPonto();
  } catch (e) {
    if (e.message === 'Sessão expirada.' || e.message === 'Senha provisória.') return false;
    mostrarMensagemDoPeriodo('Erro de conexão.', 'error');
  } finally {
    Acessibilidade.travar(botao, false);
  }
  return false;
}

async function carregarMinhasInclusoes() {
  const area = document.getElementById('minhasInclusoes');
  try {
    const res = await API.get('/ponto/inclusoes?tamanho=10');
    if (!res.ok) return;
    const lista = await res.json();
    area.style.display = lista.length ? 'block' : 'none';
    const tbody = document.querySelector('#tableInclusoes tbody');
    tbody.replaceChildren(
      ...lista.map((r) => {
        const linha = document.createElement('tr');
        [`${r.data} ${r.hora}`, r.tipoLabel, r.justificativa || ''].forEach(
          (texto, posicao) => {
            const celula = document.createElement('td');
            if (r.desconsiderada && posicao < 2) {
              const riscado = document.createElement('del');
              riscado.textContent = texto;
              celula.appendChild(riscado);
            } else {
              celula.textContent = texto;
            }
            if (r.desconsiderada && posicao === 2) {
              celula.append(
                document.createElement('br'),
                `Desconsiderada pelo RH. Motivo: ${r.motivoDaDesconsideracao}`
              );
            }
            linha.appendChild(celula);
          }
        );
        return linha;
      })
    );
  } catch (e) {
    console.error(e);
  }
}

// Selos: a origem (incluída) e o horário fora do limite (depois das 23:30) nunca se escondem.
function seloDeInclusao(r) {
  const foraDoLimite = r.aposLimiteDoDia
    ? ' <span class="badge badge-warn" title="Marcação depois das 23:30: aceita, mas sinalizada">Após 23:30</span>'
    : '';
  return foraDoLimite + seloDeIncluida(r) + seloDeDesconsiderada(r);
}

// A marcação desconsiderada pelo RH continua registrada, mas não conta: aparece riscada, com selo e
// motivo em texto, para o sentido não depender só do risco ou da cor.
function seloDeDesconsiderada(r) {
  return r.desconsiderada
    ? ` <span class="badge badge-desconsiderada" title="O RH desconsiderou esta marcação: ela continua registrada, mas não conta nas horas">Desconsiderada</span><br><small>Motivo: ${escapeHtml(r.motivoDaDesconsideracao)}</small>`
    : '';
}

function riscada(r, html) {
  return r.desconsiderada ? `<del>${html}</del>` : html;
}

function seloDeIncluida(r) {
  return r.incluida
    ? ` <span class="badge badge-warn" title="Marcação incluída pelo funcionário, com justificativa">Incluída</span><br><small>${escapeHtml(r.justificativa)}</small>`
    : '';
}

// ── MARCAÇÕES INCOMPLETAS DA EQUIPE (#127) ───────────────────
// Só leitura para o RH e o admin; o texto entra por textContent (nome e mensagem vêm do servidor).
async function carregarIncompletas() {
  const tbody = document.querySelector('#tableIncompletas tbody');
  tbody.replaceChildren(linhaDeEstado(3, 'carregando', 'Carregando marcações incompletas…'));
  try {
    const res = await API.get('/ponto/pendencias-da-equipe');
    if (!res.ok) {
      await mostrarFalhaNaTabela(tbody, 3, res, carregarIncompletas);
      return;
    }
    const pessoas = await res.json();
    if (!pessoas.length) {
      tbody.replaceChildren(
        linhaDeEstado(3, 'vazio', 'Ninguém com marcação incompleta nos últimos 30 dias.')
      );
      return;
    }
    tbody.replaceChildren(
      ...pessoas.map((p) => {
        const linha = document.createElement('tr');
        const matricula = document.createElement('td');
        matricula.textContent = p.matricula;
        const nome = document.createElement('td');
        nome.textContent = p.nome;
        const pendencias = document.createElement('td');
        const lista = document.createElement('ul');
        lista.className = 'lista-sem-marcador';
        p.pendencias.forEach((x) => {
          const item = document.createElement('li');
          item.textContent = `${dataBr(x.dia)}: ${x.mensagem}`;
          lista.appendChild(item);
        });
        pendencias.appendChild(lista);
        linha.append(matricula, nome, pendencias);
        return linha;
      })
    );
  } catch (e) {
    tbody.replaceChildren(linhaDeEstado(3, 'erro', 'Erro de conexão. Tente de novo.'));
  }
}

function linhaUnicaDaTabela(colunas, texto) {
  return linhaDeEstado(colunas, 'vazio', texto);
}

function setStatusBanner(dentro, bannerId, dotId, textId) {
  const dot = document.getElementById(dotId),
    text = document.getElementById(textId);
  if (!dot || !text) return;
  dot.className = 'status-dot ' + (dentro ? 'inside' : 'outside');
  text.textContent = dentro
    ? 'Você está dentro do trabalho'
    : 'Você está fora do trabalho';
}

function renderChartFunc(dados) {
  if (graficoSemHoras(dados)) {
    if (chartFuncInstance) chartFuncInstance.destroy();
    chartFuncInstance = null;
    mostrarGraficoOuVazio('chartFunc', 'vazioChartFunc', true);
    return;
  }
  mostrarGraficoOuVazio('chartFunc', 'vazioChartFunc', false);
  descreverGrafico('chartFunc', 'Minhas horas nos últimos 7 dias', dados);
  const ctx = document.getElementById('chartFunc').getContext('2d');
  if (chartFuncInstance) chartFuncInstance.destroy();
  chartFuncInstance = new Chart(ctx, {
    type: 'line',
    data: {
      labels: dados.map((h) => h.dia),
      datasets: [
        {
          label: 'Horas',
          data: dados.map((h) => h.horas),
          borderColor: '#6366f1',
          backgroundColor: 'rgba(99,102,241,0.15)',
          borderWidth: 2,
          pointBackgroundColor: '#6366f1',
          pointRadius: 4,
          fill: true,
          tension: 0.3,
        },
      ],
    },
    options: {
      responsive: true,
      maintainAspectRatio: false,
      plugins: { legend: { display: false } },
      scales: {
        x: {
          grid: { color: 'rgba(255,255,255,0.05)' },
          ticks: { color: '#94a3b8' },
        },
        y: {
          grid: { color: 'rgba(255,255,255,0.05)' },
          ticks: { color: '#94a3b8' },
          beginAtZero: true,
        },
      },
    },
  });
}

function renderHistorico(lista) {
  const tbody = document.querySelector('#tableHistorico tbody');
  const tipoColors = {
    ENTRADA: 'badge-in',
    SAIDA_INTERVALO: 'badge-out',
    RETORNO_INTERVALO: 'badge-blue',
    SAIDA_INTERMEDIARIA: 'badge-warn',
    RETORNO_INTERMEDIARIO: 'badge-blue',
    SAIDA_FINAL: 'badge-out',
  };
  renderizarHtml(tbody, (lista || [])
    .map(
      (r) => `
        <tr>
            <td>${riscada(r, `<strong>${escapeHtml(r.data)}</strong> ${escapeHtml(r.hora)}`)}</td>
            <td>${riscada(r, `<span class="badge ${tipoColors[r.tipoMarcacao] || ''}">${escapeHtml(r.tipoLabel)}</span>`)}${seloDeInclusao(r)}</td>
            <td class="texto-suave fs-80">${celulaDeLocal(r.nomeLocal, r.latitude, r.longitude, r.localizacaoRestrita)}</td>
        </tr>`
    )
    .join(''));
  if (!tbody.children.length) {
    tbody.replaceChildren(linhaDeEstado(3, 'vazio', 'Nenhuma marcação recente. A primeira marcação aparece aqui.'));
  }
}

// Local da marcação: o nome digitado e, para conferência posterior, a coordenada com link para o mapa.
// Os números são validados antes de entrar na URL; o nome sempre passa por escapeHtml (é texto livre do usuário).
function celulaDeLocal(nomeLocal, latitude, longitude, restrita) {
  const nome = escapeHtml(nomeLocal) || '--';
  // O administrador não vê a coordenada de outros: é do funcionário e do auditor.
  if (restrita) return `${nome}<br><small>localização restrita à auditoria</small>`;
  const lat = Number(latitude);
  const lon = Number(longitude);
  const temCoordenadas =
    latitude != null &&
    longitude != null &&
    Number.isFinite(lat) &&
    Number.isFinite(lon) &&
    Math.abs(lat) <= 90 &&
    Math.abs(lon) <= 180;
  if (!temCoordenadas) return `${nome}<br><small>sem localização</small>`;
  const url = `https://www.openstreetmap.org/?mlat=${lat}&mlon=${lon}#map=18/${lat}/${lon}`;
  return `${nome}<br><a class="link-mapa" href="${url}" target="_blank" rel="noopener noreferrer" title="Abrir no mapa (OpenStreetMap)"><i class="bi bi-geo-alt"></i> ${lat.toFixed(5)}, ${lon.toFixed(5)}</a>`;
}

function avisoDaCoordenada(latitude, longitude) {
  const lat = Number(latitude);
  const lon = Number(longitude);
  const temCoordenadas =
    latitude != null &&
    longitude != null &&
    Number.isFinite(lat) &&
    Number.isFinite(lon) &&
    Math.abs(lat) <= 90 &&
    Math.abs(lon) <= 180;
  if (!temCoordenadas) return '';
  return '<br><small class="aviso-coordenada">A coordenada é um indício para conferir a jornada, não uma prova.</small>';
}

// ── BATER PONTO ──────────────────────────────────────────────
// aoConcluir adia o fechamento do formulário até a resposta, para o foco ir direto ao estado novo.
async function carregarTiposPonto(aoConcluir) {
  tipoSelecionado = null;
  geoCoords = null;
  const fecharFormulario = () => {
    document.getElementById('tiposContainer').style.display = 'block';
    document.getElementById('pontoForm').style.display = 'none';
    document.getElementById('pontoMsg').textContent = '';
    definirMensagem(document.getElementById('pontoMsg'), '');
  };
  if (!aoConcluir) {
    fecharFormulario();
    await buscarTiposPonto();
    return;
  }
  await buscarTiposPonto();
  aoConcluir();
  fecharFormulario();
}

async function buscarTiposPonto() {
  try {
    const res = await API.get('/ponto/tipos-disponiveis');
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      document.getElementById('statusTextPonto').textContent = 'Não disponível';
      mostrarBloco(document.getElementById('tiposBtns'), falha.tipo, falha.texto, {
        rotulo: 'Tentar de novo',
        aoClicar: () => carregarTiposPonto(),
      });
      return;
    }
    const d = await res.json();
    setStatusBanner(
      d.dentroDoTrabalho,
      'statusBannerPonto',
      'statusDotPonto',
      'statusTextPonto'
    );
    carregarPendenciasDeMarcacao('avisoPendenciasPonto');
    prepararInclusaoDeMarcacao(
      d.inclusaoDeMarcacaoHabilitada,
      d.diasDaJanelaDeInclusao,
      d.estabelecimentoId
    );
    if (mostrarAvisoDeCadastro(d)) return;
    avisoEsqueciEntrada(d);
    renderTiposBtns(d);
  } catch (e) {
    console.error(e);
    document.getElementById('statusTextPonto').textContent = 'Erro de conexão';
    mostrarBloco(document.getElementById('tiposBtns'), 'erro', 'Erro de conexão com o servidor. Tente de novo.', {
      rotulo: 'Tentar de novo',
      aoClicar: () => carregarTiposPonto(),
    });
  }
}

// Antes de o funcionário tentar marcar: se faltar CPF ou estabelecimento, explica e esconde os botões.
function mostrarAvisoDeCadastro(d) {
  const aviso = document.getElementById('avisoCadastro');
  const incompleto = d.cadastroCompleto === false;
  const emFerias = Boolean(d.feriasAte);
  aviso.style.display = incompleto || emFerias ? 'block' : 'none';
  aviso.textContent = incompleto
    ? `${d.pendenciaDoCadastro || 'Cadastro incompleto.'} Procure o RH para completar o cadastro antes de marcar o ponto.`
    : emFerias
    ? `Você está em férias até ${dataBr(d.feriasAte)}. Se trabalhar, registre o ponto. A ocorrência será sinalizada ao RH.`
    : '';
  if (incompleto) document.getElementById('tiposBtns').replaceChildren();
  return incompleto;
}

function avisoEsqueciEntrada(d) {
  const el = document.getElementById('avisoEsqueciEntrada');
  if (!el) return;
  const soEntrada =
    d.tipos &&
    d.tipos.length === 1 &&
    d.tipos[0].tipo === 'ENTRADA' &&
    !d.turnoEncerrado;
  const mostrar = d.inclusaoDeMarcacaoHabilitada && soEntrada;
  el.style.display = mostrar ? 'block' : 'none';
  if (mostrar) {
    el.textContent =
      'Esqueceu de registrar a entrada no horário certo? Use “Incluir marcação esquecida” ' +
      'abaixo com o horário real. Depois não bata outra entrada — siga com saída de intervalo ou saída final quando for o caso.';
  }
}

function renderTiposBtns(d) {
  const container = document.getElementById('tiposBtns');
  container.replaceChildren();

  if (d.turnoEncerrado) {
    mostrarBloco(container, 'vazio', 'Turno encerrado. Até amanhã!');
    return;
  }
  if (!d.tipos || !d.tipos.length) {
    mostrarBloco(container, 'vazio', 'Nenhuma marcação disponível. Aguarde o próximo horário do turno.');
    return;
  }

  d.tipos.forEach((t) => {
    const btn = document.createElement('button');
    btn.className = `btn-tipo btn-tipo-${t.cor}`;
    renderizarHtml(btn, `<i class="bi ${getTipoIcon(t.tipo)}"></i><span>${escapeHtml(t.label)}</span>`);
    btn.onclick = () => selecionarTipo(t);
    container.appendChild(btn);
  });
}

function getTipoIcon(tipo) {
  const icons = {
    ENTRADA: 'bi-box-arrow-in-right',
    SAIDA_INTERVALO: 'bi-cup-hot',
    RETORNO_INTERVALO: 'bi-arrow-return-right',
    SAIDA_INTERMEDIARIA: 'bi-person-walking',
    RETORNO_INTERMEDIARIO: 'bi-arrow-return-right',
    SAIDA_FINAL: 'bi-box-arrow-right',
  };
  return icons[tipo] || 'bi-clock';
}

function selecionarTipo(tipoInfo) {
  tipoSelecionado = tipoInfo;
  geoCoords = null;
  document.getElementById('tiposContainer').style.display = 'none';
  document.getElementById('pontoForm').style.display = 'block';
  document.getElementById('btnConfirmar').disabled = true;
  Acessibilidade.travar(document.getElementById('btnConfirmar'), false);
  document.getElementById('nomeLocalInput').value = '';

  const badge = document.getElementById('tipoSelecionadoBadge');
  renderizarHtml(badge, `<i class="bi ${getTipoIcon(tipoInfo.tipo)}"></i> ${escapeHtml(tipoInfo.label)}`);
  badge.className = `tipo-selecionado tipo-${tipoInfo.cor}`;

  solicitarGeolocalizacao();
  Acessibilidade.focar(document.getElementById('nomeLocalInput'));
}

function cancelarSelecao() {
  tipoSelecionado = null;
  geoCoords = null;
  document.getElementById('tiposContainer').style.display = 'block';
  document.getElementById('pontoForm').style.display = 'none';
  Acessibilidade.focar(document.querySelector('#tiposBtns button'));
}

const BOTAO_TENTAR_GEO =
  '<button type="button" class="btn-geo-retry" data-acao="solicitarGeolocalizacao"><i class="bi bi-arrow-clockwise"></i> Tentar novamente</button>';
const BOTAO_SEM_GPS =
  '<button type="button" class="btn-geo-skip" data-acao="prosseguirSemGeo">Prosseguir sem GPS</button>';

function precisaoEmMetros(valor) {
  const metros = Number(valor);
  if (!Number.isFinite(metros) || metros < 0) return null;
  return Math.round(metros);
}

function coordenadaExibida(valor) {
  return Number(valor).toFixed(6);
}

function solicitarGeolocalizacao() {
  const geoStatus = document.getElementById('geoStatus');
  renderizarHtml(geoStatus, '<i class="bi bi-hourglass-split"></i> Obtendo localização...');
  geoStatus.className = 'geo-status geo-loading';

  if (!navigator.geolocation) {
    renderizarHtml(geoStatus, '<i class="bi bi-exclamation-triangle"></i> Geolocalização não suportada neste navegador.<br>' +
      BOTAO_SEM_GPS);
    geoStatus.className = 'geo-status geo-error';
    return;
  }

  navigator.geolocation.getCurrentPosition(
    (pos) => {
      geoCoords = {
        latitude: pos.coords.latitude,
        longitude: pos.coords.longitude,
      };
      const precisao = precisaoEmMetros(pos.coords.accuracy);
      if (precisao == null) {
        renderizarHtml(geoStatus,
          `<i class="bi bi-geo-alt-fill"></i> Localização obtida (${escapeHtml(coordenadaExibida(geoCoords.latitude))}, ${escapeHtml(coordenadaExibida(geoCoords.longitude))}). O aparelho não informou a precisão.<br>` +
          BOTAO_TENTAR_GEO + BOTAO_SEM_GPS);
        geoStatus.className = 'geo-status geo-warn';
      } else if (precisao <= 100) {
        renderizarHtml(geoStatus,
          `<i class="bi bi-geo-alt-fill"></i> Localização obtida ✓ (${escapeHtml(coordenadaExibida(geoCoords.latitude))}, ${escapeHtml(coordenadaExibida(geoCoords.longitude))}), precisão de cerca de ${escapeHtml(String(precisao))} m`);
        geoStatus.className = 'geo-status geo-ok';
      } else if (precisao <= 1000) {
        renderizarHtml(geoStatus,
          `<i class="bi bi-exclamation-triangle"></i> Precisão baixa: cerca de ${escapeHtml(String(precisao))} m (${escapeHtml(coordenadaExibida(geoCoords.latitude))}, ${escapeHtml(coordenadaExibida(geoCoords.longitude))}). Você pode tentar de novo ou marcar com esta posição.<br>` +
          BOTAO_TENTAR_GEO + BOTAO_SEM_GPS);
        geoStatus.className = 'geo-status geo-warn';
      } else {
        renderizarHtml(geoStatus,
          `<i class="bi bi-exclamation-triangle"></i> Precisão de cerca de ${escapeHtml(String(precisao))} m (${escapeHtml(coordenadaExibida(geoCoords.latitude))}, ${escapeHtml(coordenadaExibida(geoCoords.longitude))}). Um computador sem GPS estima a posição por Wi-Fi ou IP. Prefira o celular com GPS ligado.<br>` +
          BOTAO_TENTAR_GEO + BOTAO_SEM_GPS);
        geoStatus.className = 'geo-status geo-error';
      }
      verificarPodeConfirmar();
    },
    () => {
      renderizarHtml(geoStatus, '<i class="bi bi-geo-alt-fill"></i> Permissão de localização negada.<br>' +
        BOTAO_TENTAR_GEO + BOTAO_SEM_GPS);
      geoStatus.className = 'geo-status geo-error';
    },
    { timeout: 10000, enableHighAccuracy: true }
  );
}

function prosseguirSemGeo() {
  geoCoords = { latitude: null, longitude: null };
  const geoStatus = document.getElementById('geoStatus');
  renderizarHtml(geoStatus, '<i class="bi bi-geo-alt"></i> Registro sem localização GPS');
  geoStatus.className = 'geo-status geo-skip';
  verificarPodeConfirmar();
}

function verificarPodeConfirmar() {
  const nomeLocal = document.getElementById('nomeLocalInput').value.trim();
  document.getElementById('btnConfirmar').disabled = !(
    geoCoords && nomeLocal.length > 0
  );
}

document.addEventListener('DOMContentLoaded', () => {
  const nomeInput = document.getElementById('nomeLocalInput');
  if (nomeInput) nomeInput.addEventListener('input', verificarPodeConfirmar);
});

async function confirmarPonto() {
  if (Acessibilidade.travado(document.getElementById('btnConfirmar'))) return;
  const nomeLocal = document.getElementById('nomeLocalInput').value.trim();
  if (!nomeLocal) {
    const msgDiv = document.getElementById('pontoMsg');
    msgDiv.textContent = 'Informe o nome do local.';
    definirMensagem(msgDiv, 'error');
    Acessibilidade.marcarErro(document.getElementById('nomeLocalInput'), msgDiv);
    return;
  }
  if (!geoCoords) {
    const msgDiv = document.getElementById('pontoMsg');
    msgDiv.textContent = 'Aguarde a geolocalização.';
    definirMensagem(msgDiv, 'warning');
    return;
  }

  const btn = document.getElementById('btnConfirmar');
  const msgDiv = document.getElementById('pontoMsg');
  Acessibilidade.travar(btn, true);
  msgDiv.textContent = 'Registrando...';
  definirMensagem(msgDiv, '');

  try {
    const res = await API.post('/ponto/bater', {
      tipoMarcacao: tipoSelecionado.tipo,
      nomeLocal,
      latitude: geoCoords.latitude,
      longitude: geoCoords.longitude,
    });
    const text = await res.text();
    if (res.ok) {
      msgDiv.textContent = text;
      msgDiv.classList.add('success');
      tipoSelecionado = null;
      geoCoords = null;
      setTimeout(() => carregarTiposPonto(() => {
        const foco = document.activeElement;
        const acompanhava = !foco || foco === document.body || foco.id === 'pageTitle'
          || document.getElementById('pontoForm').contains(foco);
        if (acompanhava) Acessibilidade.focar(document.getElementById('statusBannerPonto'));
      }), 1500);
    } else {
      msgDiv.textContent = text;
      msgDiv.classList.add('error');
      Acessibilidade.travar(btn, false);
    }
  } catch (e) {
    msgDiv.textContent = 'Erro de conexão.';
    msgDiv.classList.add('error');
    Acessibilidade.travar(btn, false);
  }
}

// ── BANCO DE HORAS ───────────────────────────────────────────
async function carregarBancoHoras() {
  carregarPendenciasDeMarcacao('avisoPendenciasBanco');
  const estado = document.getElementById('estadoBanco');
  mostrarBloco(estado, 'carregando', 'Carregando o banco de horas…');
  try {
    const res = await API.get('/banco-horas');
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      mostrarBloco(estado, falha.tipo, falha.texto, {
        rotulo: 'Tentar de novo',
        aoClicar: () => carregarBancoHoras(),
      });
      return;
    }
    estado.replaceChildren();
    const d = await res.json();

    const saldoEl = document.getElementById('saldoValor');
    saldoEl.textContent = d.saldoFormatado;
    saldoEl.className =
      'saldo-value ' + (d.saldo >= 0 ? 'saldo-positivo' : 'saldo-negativo');

    document.getElementById('saldoTrabalhado').textContent =
      d.totalTrabalhado.toFixed(1) + 'h';
    document.getElementById('saldoEsperado').textContent =
      d.totalEsperado.toFixed(1) + 'h';
    document.getElementById('saldoCompensado').textContent =
      d.totalCompensado.toFixed(1) + 'h';

    renderCompensacoes(d.compensacoes);
  } catch (e) {
    console.error(e);
    mostrarBloco(estado, 'erro', 'Erro de conexão. Tente de novo.', {
      rotulo: 'Tentar de novo',
      aoClicar: () => carregarBancoHoras(),
    });
  }
}

function renderCompensacoes(lista) {
  const tbody = document.querySelector('#tableCompensacoes tbody');
  const empty = document.getElementById('emptyCompensacoes');
  if (!lista || !lista.length) {
    tbody.replaceChildren();
    empty.style.display = 'block';
    return;
  }
  empty.style.display = 'none';
  renderizarHtml(tbody, lista
    .map(
      (c) => `
        <tr>
            <td>${escapeHtml(c.dataCompensacao)}</td>
            <td><span class="badge badge-blue">${escapeHtml(c.tipoLabel)}</span></td>
            <td>${c.horasCompensadas}h</td>
            <td>${escapeHtml(c.motivo)}</td>
        </tr>`
    )
    .join(''));
}

document.addEventListener('DOMContentLoaded', () => {
  const form = document.getElementById('formCompensacao');
  if (!form) return;
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const msgDiv = document.getElementById('compMsg');
    const btn = form.querySelector('button[type=submit]');
    if (Acessibilidade.travado(btn)) return;
    const dataVal = document.getElementById('c-data').value;
    const [ano, mes, dia] = dataVal.split('-');
    const dataFormatada = `${dia}/${mes}/${ano}`;

    Acessibilidade.travar(btn, true);
    msgDiv.textContent = 'Registrando...';
    definirMensagem(msgDiv, '');

    try {
      const res = await API.post('/banco-horas/compensacao', {
        motivo: document.getElementById('c-motivo').value,
        horasCompensadas: parseFloat(document.getElementById('c-horas').value),
        tipo: document.getElementById('c-tipo').value,
        dataCompensacao: dataFormatada,
      });
      if (res.ok) {
        msgDiv.textContent = 'Compensação registrada!';
        msgDiv.classList.add('success');
        form.reset();
        document.getElementById('c-horas').value = '1';
        setDefaultDate();
        carregarBancoHoras();
      } else {
        msgDiv.textContent = await res.text();
        msgDiv.classList.add('error');
      }
    } catch (e) {
      msgDiv.textContent = 'Erro de conexão.';
      msgDiv.classList.add('error');
    } finally {
      Acessibilidade.travar(btn, false);
    }
  });
});

// ── CARGOS (ADMIN) ───────────────────────────────────────────
// Também escapa aspas: o resultado vai em texto e dentro de atributos (aria-label, value).
function escapeHtml(text) {
  if (text == null) return '';
  return String(text)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

async function preencherGruposNoFormCargo() {
  const sel = document.getElementById('cargo-grupo');
  if (!sel) return;
  try {
    const res = await API.get('/cargos/grupos');
    if (!res.ok) return;
    const grupos = await res.json();
    renderizarHtml(sel, grupos
      .map((g) => `<option value="${escapeHtml(g.codigo)}">${escapeHtml(g.nome)}</option>`)
      .join(''));
  } catch (e) {
    console.error(e);
  }
}

// O cargo atual entra na lista mesmo desativado: quem já o tem continua com ele.
async function preencherCargoDaEdicao(f) {
  const sel = document.getElementById('e-cargo');
  const opcao = (id, nome) => `<option value="${id}">${escapeHtml(nome)}</option>`;
  const atual = f.cargo ? opcao(f.cargo.id, f.cargo.grupoNome) : '';
  renderizarHtml(sel, '<option value="">— Sem cargo —</option>' + atual);
  sel.value = f.cargo ? String(f.cargo.id) : '';
  try {
    const res = await API.get('/cargos?somenteAtivos=true');
    if (!res.ok || funcionarioEmEdicao !== f) return;
    const outros = (await res.json()).filter((c) => !f.cargo || c.id !== f.cargo.id);
    const escolhido = sel.value;
    adicionarHtml(sel, outros.map((c) => opcao(c.id, c.grupoNome)).join(''));
    sel.value = escolhido;
  } catch (e) {
    console.error(e);
  }
}

function mudancaDeCargo(f) {
  const escolhido = document.getElementById('e-cargo').value;
  const atual = f.cargo ? String(f.cargo.id) : '';
  if (escolhido === atual) return {};
  return escolhido ? { cargoId: Number(escolhido) } : { removerCargo: true };
}

async function preencherSelectCargosFuncionario() {
  const sel = document.getElementById('c-cargo');
  if (!sel) return;
  const atual = sel.value;
  try {
    const res = await API.get('/cargos?somenteAtivos=true');
    if (!res.ok) return;
    const lista = await res.json();
    renderizarHtml(sel, '<option value="">— Sem cargo —</option>' +
      lista
        .map((c) => `<option value="${c.id}">${escapeHtml(c.grupoNome)}</option>`)
        .join(''));
    if (atual) sel.value = atual;
  } catch (e) {
    console.error(e);
  }
}

let cargoEmEdicao = null;
let cargosCarregados = [];

async function carregarTabelaCargos() {
  const tbody = document.querySelector('#tableCargos tbody');
  const empty = document.getElementById('emptyCargos');
  if (!tbody) return;
  try {
    const res = await API.get('/cargos');
    if (!res.ok) {
      if (empty) empty.style.display = 'none';
      await mostrarFalhaNaTabela(tbody, 4, res, carregarTabelaCargos);
      return;
    }
    cargosCarregados = await res.json();
    if (!cargosCarregados.length) {
      tbody.replaceChildren(linhaDeEstado(4, 'vazio', 'Nenhum cargo cadastrado. Crie o primeiro ao lado.'));
      if (empty) empty.style.display = 'block';
      return;
    }
    if (empty) empty.style.display = 'none';
    tbody.replaceChildren(...cargosCarregados.map(linhaDeCargo));
  } catch (e) {
    console.error(e);
    tbody.replaceChildren(linhaDeEstado(4, 'erro', 'Erro de conexão. Tente de novo.'));
  }
}

// Texto sempre por textContent; as ações são botões com data-acao e data-id (sem manipulador inline).
function linhaDeCargo(c) {
  const linha = document.createElement('tr');
  const tipo = document.createElement('td');
  const forte = document.createElement('strong');
  forte.textContent = c.grupoNome;
  tipo.appendChild(forte);
  const quantos = document.createElement('td');
  quantos.textContent = String(c.funcionarios);
  const situacao = document.createElement('td');
  const selo = document.createElement('span');
  selo.className = 'badge ' + (c.ativo ? 'badge-in' : 'badge-warn');
  selo.textContent = c.ativo ? 'Ativo' : 'Inativo';
  situacao.appendChild(selo);
  const acoes = document.createElement('td');
  acoes.className = 'acoes-da-linha';
  acoes.append(
    botaoDeCargo('editarCargo', c.id, 'bi-pencil', `Alterar o tipo do cargo ${c.grupoNome}`),
    botaoDeCargo(
      'alternarCargo',
      c.id,
      c.ativo ? 'bi-toggle-on' : 'bi-toggle-off',
      `${c.ativo ? 'Desativar' : 'Ativar'} o cargo ${c.grupoNome}`
    ),
    botaoDeCargo('excluirCargo', c.id, 'bi-trash', `Excluir o cargo ${c.grupoNome}`)
  );
  linha.append(tipo, quantos, situacao, acoes);
  return linha;
}

function botaoDeCargo(acao, id, icone, rotulo) {
  const botao = document.createElement('button');
  botao.type = 'button';
  botao.className = 'btn-sm';
  botao.dataset.acao = acao;
  botao.dataset.id = String(id);
  botao.title = rotulo;
  botao.setAttribute('aria-label', rotulo);
  const i = document.createElement('i');
  i.className = 'bi ' + icone;
  i.setAttribute('aria-hidden', 'true');
  botao.appendChild(i);
  return botao;
}

function mensagemDoCargo(texto, sucesso) {
  const msg = document.getElementById('cargoMsg');
  msg.textContent = texto;
  definirMensagem(msg, sucesso ? 'success' : 'error');
}

function editarCargo(id) {
  const c = cargosCarregados.find((x) => x.id === id);
  if (!c) return;
  cargoEmEdicao = c;
  document.getElementById('cargoFormTitulo').textContent = 'Alterar o tipo do cargo';
  document.getElementById('cargo-grupo').value = c.grupo;
  document.getElementById('btnSalvarCargo').textContent = 'Salvar alteração';
  exibir(document.getElementById('btnCancelarCargo'), true);
  mensagemDoCargo('', true);
  Acessibilidade.abrirPainel('cargo', document.getElementById('cargo-grupo'));
}

function cancelarEdicaoDeCargo() {
  const cancelou = document.activeElement === document.getElementById('btnCancelarCargo');
  cargoEmEdicao = null;
  document.getElementById('cargoFormTitulo').textContent = 'Novo cargo';
  document.getElementById('btnSalvarCargo').textContent = 'Cadastrar cargo';
  exibir(document.getElementById('btnCancelarCargo'), false);
  mensagemDoCargo('', true);
  if (cancelou) Acessibilidade.fecharPainel('cargo');
}

async function alternarCargo(id) {
  const c = cargosCarregados.find((x) => x.id === id);
  if (!c) return;
  await mudarCargo(API.patch(`/cargos/${id}/${c.ativo ? 'desativar' : 'ativar'}`));
}

async function excluirCargo(id) {
  const c = cargosCarregados.find((x) => x.id === id);
  if (!c) return;
  if (!(await confirmarNaTela(`Excluir o cargo ${c.grupoNome}? Isso não pode ser desfeito.`, 'Excluir'))) return;
  await mudarCargo(API.request('DELETE', `/cargos/${id}`));
}

// Executa a chamada e mostra o que o servidor respondeu (ele explica a recusa, ex.: cargo em uso).
async function mudarCargo(chamada) {
  try {
    const res = await chamada;
    if (res.ok) {
      mensagemDoCargo('', true);
      if (cargoEmEdicao) cancelarEdicaoDeCargo();
      await carregarTabelaCargos();
    } else {
      mensagemDoCargo(await res.text(), false);
    }
  } catch (e) {
    mensagemDoCargo('Erro de conexão.', false);
  }
}

document.addEventListener('DOMContentLoaded', () => {
  const formCargo = document.getElementById('formCargo');
  if (!formCargo) return;
  formCargo.addEventListener('submit', async (e) => {
    e.preventDefault();
    const btn = formCargo.querySelector('button[type=submit]');
    if (Acessibilidade.travado(btn)) return;
    const grupo = document.getElementById('cargo-grupo').value;
    const rotulo = btn.textContent;
    Acessibilidade.travar(btn, true);
    btn.textContent = 'Salvando…';
    mensagemDoCargo('Salvando...', true);
    try {
      const res = cargoEmEdicao
        ? await API.put(`/cargos/${cargoEmEdicao.id}`, { grupo })
        : await API.post('/cargos', { grupo });
      if (res.ok) {
        const alterou = !!cargoEmEdicao;
        if (alterou) cancelarEdicaoDeCargo();
        mensagemDoCargo(alterou ? 'Cargo alterado!' : 'Cargo cadastrado!', true);
        avisarNaTela(alterou ? 'Cargo alterado.' : 'Cargo cadastrado.', 'success');
        carregarTabelaCargos();
      } else {
        mensagemDoCargo(await res.text(), false);
      }
    } catch (err) {
      mensagemDoCargo('Erro de conexão.', false);
    } finally {
      Acessibilidade.travar(btn, false);
      btn.textContent = rotulo;
    }
  });
});

// ── FUNCIONÁRIOS (ADMIN) ─────────────────────────────────────
// Tamanho da página = o teto do servidor (200): com a equipe de hoje cabe tudo em uma página. Passou
// disso, o total vem em X-Total-Count e a tela mostra a paginação. As pendências abaixo valem para a
// página carregada.
const FUNCIONARIOS_POR_PAGINA = 200;

async function carregarFuncionarios(pagina = 0) {
  try {
    await carregarOpcoesDeEstabelecimento();
    const situacao = document.getElementById('func-situacao').value;
    const res = await API.get(
      `/funcionarios?pagina=${pagina}&tamanho=${FUNCIONARIOS_POR_PAGINA}` +
        (situacao ? `&ativo=${situacao}` : '')
    );
    const corpoFunc = document.querySelector('#tableFuncionarios tbody');
    if (!res.ok) {
      await mostrarFalhaNaTabela(corpoFunc, 7, res, () => carregarFuncionarios(pagina));
      return;
    }
    funcionariosCarregados = await res.json();
    const total = parseInt(res.headers.get('X-Total-Count') || '0', 10);
    auditoriaPaginacao(
      '#funcPaginacao',
      {
        pagina,
        total: total > FUNCIONARIOS_POR_PAGINA ? total : 0,
        totalPaginas: Math.ceil(total / FUNCIONARIOS_POR_PAGINA),
      },
      carregarFuncionarios
    );
    if (!funcionariosCarregados.length) {
      const filtrado = !!situacao;
      corpoFunc.replaceChildren(linhaDeEstado(
        7,
        'vazio',
        filtrado ? 'Nenhum funcionário com este filtro.' : 'Nenhum funcionário cadastrado. Cadastre o primeiro ao lado.',
        filtrado
          ? {
              rotulo: 'Limpar filtro',
              aoClicar: () => {
                document.getElementById('func-situacao').value = '';
                carregarFuncionarios();
              },
            }
          : { rotulo: 'Ir ao cadastro', aoClicar: () => document.getElementById('c-nome').focus() }
      ));
    } else {
      renderizarHtml(corpoFunc, funcionariosCarregados.map(linhaDeFuncionario).join(''));
    }
    // Só inativos não têm pendência: o painel continua com o que foi carregado antes.
    if (situacao !== 'false') renderPendencias();
    carregarPedidosDeSenha();
  } catch (e) {
    const corpoFunc = document.querySelector('#tableFuncionarios tbody');
    if (corpoFunc) corpoFunc.replaceChildren(linhaDeEstado(7, 'erro', 'Erro de conexão. Tente de novo.'));
  }
}

/** Carga semanal com vírgula, como se fala: 44 -> "44", 42.5 -> "42,5". */
function cargaParaTexto(carga) {
  return String(carga).replace('.', ',');
}

// Campo de texto e não type="number": num navegador em inglês o campo numérico descarta a vírgula
// ("4,5" viraria 45). O formato é barrado pelo pattern do campo; a faixa, pelo servidor.
function lerCarga(texto) {
  return parseFloat(texto.trim().replace(',', '.'));
}

let jornadaDoCadastro = null;
let jornadaDaEdicao = null;

/** O padrão em ciclo que vale numa data: o de hoje ou, da próxima vigência em diante, o dela. */
function padraoNaData(f, data) {
  const proxima = f.proximaCargaVigenteDesde;
  const padrao = proxima && data >= proxima ? f.proximoPadraoDeJornada : f.padraoDeJornada;
  return padrao || null;
}

/** Avisa antes de salvar quando o pedido vai tirar o padrão em ciclo do funcionário. */
function avisarRemocaoDoPadrao() {
  if (!funcionarioEmEdicao) return;
  const data = document.getElementById('e-carga-desde').value || hojeIso();
  const remove =
    !jornadaDaEdicao.ler(null, data) && !!padraoNaData(funcionarioEmEdicao, data);
  const aviso = document.getElementById('e-padrao-aviso');
  aviso.textContent = remove
    ? `Ao salvar, o padrão em ciclo deixa de valer a partir de ${data.split('-').reverse().join('/')}.`
    : '';
  exibir(aviso, remove);
}

/** A carga já agendada para uma data futura, se houver (" · 30h a partir de 01/12/2026"). */
function proximaCargaTexto(f) {
  if (!f.proximaCargaHorariaSemanal || !f.proximaCargaVigenteDesde) return '';
  const [ano, mes, dia] = f.proximaCargaVigenteDesde.split('-');
  return ` · ${cargaParaTexto(f.proximaCargaHorariaSemanal)}h a partir de ${dia}/${mes}/${ano}`;
}

/** Hoje no relógio do navegador, no formato do campo de data (aaaa-mm-dd). */
function hojeIso() {
  const d = new Date();
  const doisDigitos = (n) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${doisDigitos(d.getMonth() + 1)}-${doisDigitos(d.getDate())}`;
}

function linhaDeFuncionario(f) {
  const estab = nomeDoEstabelecimento(f.estabelecimentoId);
  const celulaEstab = estab
    ? escapeHtml(estab)
    : `<span class="badge badge-warn">${f.estabelecimentoId == null ? 'Pendente' : 'Inativo'}</span>`;
  return `
            <tr>
                <td>${escapeHtml(f.matricula)}</td>
                <td><strong>${escapeHtml(f.nome)}</strong>${f.ativo ? '' : ' <span class="badge badge-red">Inativo</span>'}<br><small class="texto-suave">${f.cpfMascarado ? 'CPF ' + escapeHtml(f.cpfMascarado) : 'CPF pendente'}</small></td>
                <td>${f.cargo ? escapeHtml(f.cargo.grupoNome) : '—'}</td>
                <td>${escapeHtml(f.turno)}<br><small class="texto-suave">${cargaParaTexto(f.cargaHorariaSemanal)}h/sem${f.padraoDeJornada ? ' (padrão em ciclo)' : ''}${proximaCargaTexto(f)}</small></td>
                <td>${celulaEstab}</td>
                <td>${escapeHtml(f.perfilLabel || f.perfil)}</td>
                <td class="acoes-da-linha">${acoesDaLinha(f)}</td>
            </tr>`;
}

// ── ESTABELECIMENTOS NO CADASTRO, PENDÊNCIAS E VÍNCULO EM LOTE ─
let estabelecimentoOpcoes = [];
let funcionariosCarregados = [];
let funcionarioEmEdicao = null;

async function carregarOpcoesDeEstabelecimento() {
  try {
    const res = await API.get('/estabelecimentos/opcoes');
    if (res.ok) estabelecimentoOpcoes = await res.json();
  } catch (e) {
    console.error(e);
  }
  preencherSelectsDeEstabelecimento();
}

function preencherSelectsDeEstabelecimento() {
  const opcoes =
    '<option value="">— Selecione —</option>' +
    estabelecimentoOpcoes
      .map((o) => `<option value="${o.id}">${escapeHtml(o.nome)}</option>`)
      .join('');
  ['c-estabelecimento', 'e-estabelecimento', 'lote-estabelecimento', 'fer-estabelecimento', 'esc-estabelecimento'].forEach(
    (id) => {
      const sel = document.getElementById(id);
      if (!sel) return;
      const atual = sel.value;
      renderizarHtml(sel, opcoes);
      if (atual) sel.value = atual;
    }
  );
}

function nomeDoEstabelecimento(id) {
  if (id == null) return null;
  const opcao = estabelecimentoOpcoes.find((o) => o.id === id);
  return opcao ? opcao.nome : null;
}

// O que impede o funcionário de marcar: sem CPF, sem estabelecimento ou com um estabelecimento inativo.
function pendenciasDe(f) {
  const faltas = [];
  if (!f.cpfMascarado) faltas.push('CPF');
  if (f.estabelecimentoId == null) faltas.push('Estabelecimento');
  else if (nomeDoEstabelecimento(f.estabelecimentoId) == null)
    faltas.push('Estabelecimento inativo');
  return faltas;
}

// ── PEDIDOS "ESQUECI MINHA SENHA" ────────────────────────────
// O servidor já filtra a fila pelo que quem consulta pode atender; a tela só mostra.

let pedidosDeSenhaCarregados = [];

function mensagemDosPedidosDeSenha(texto, erro) {
  const el = document.getElementById('pedidosSenhaMsg');
  el.textContent = texto || '';
  el.classList.toggle('error', !!erro);
}

async function carregarPedidosDeSenha() {
  try {
    const res = await API.get('/recuperacao-senha/pendentes');
    if (!res.ok) return;
    const pedidos = await res.json();
    pedidosDeSenhaCarregados = pedidos;
    document.getElementById('painelPedidosSenha').classList.toggle('oculto', !pedidos.length);
    document.getElementById('pedidosSenhaTotal').textContent = pedidos.length;
    renderizarHtml(document.querySelector('#tablePedidosSenha tbody'), pedidos
      .map(
        (p) => `
            <tr>
                <td><strong>${escapeHtml(p.nome)}</strong><br><small class="texto-suave">${escapeHtml(p.login)}</small></td>
                <td>${escapeHtml(p.perfil)}</td>
                <td>${new Date(p.solicitadoEm).toLocaleString('pt-BR')}</td>
                <td>
                    ${p.funcionarioId ? `<button type="button" class="btn-sm" data-acao="gerarSenhaDoPedido" data-funcionario="${p.funcionarioId}">Gerar senha provisória</button>` : ''}
                    <button type="button" class="btn-sm" data-acao="dispensarPedidoDeSenha" data-id="${p.id}" title="A pessoa lembrou a senha: encerra o pedido sem alterar nada">Dispensar</button>
                </td>
            </tr>`
      )
      .join(''));
  } catch (e) {}
}

async function gerarSenhaDoPedido(funcionarioId) {
  mensagemDosPedidosDeSenha('');
  // O nome vem da lista já carregada, nunca de um atributo do HTML.
  const pedido = pedidosDeSenhaCarregados.find((p) => p.funcionarioId === funcionarioId);
  const gerou = await gerarSenhaProvisoria(
    `/funcionarios/${funcionarioId}`,
    pedido ? pedido.nome : 'a pessoa',
    (texto) => mensagemDosPedidosDeSenha(texto, true)
  );
  if (gerou) carregarPedidosDeSenha();
}

async function dispensarPedidoDeSenha(id) {
  mensagemDosPedidosDeSenha('');
  try {
    const res = await API.post(`/recuperacao-senha/${id}/dispensar`);
    if (!res.ok && res.status !== 404) {
      mensagemDosPedidosDeSenha('Não foi possível dispensar o pedido.', true);
      return;
    }
    // 404: já foi encerrado (a pessoa entrou, ou outro RH atendeu). A fila só precisa recarregar.
    carregarPedidosDeSenha();
  } catch (e) {
    mensagemDosPedidosDeSenha('Erro de conexão. Verifique o servidor.', true);
  }
}

function renderPendencias() {
  const pendentes = funcionariosCarregados
    .filter((f) => f.ativo)
    .map((f) => ({ f, faltas: pendenciasDe(f) }))
    .filter((p) => p.faltas.length > 0);
  document.getElementById('painelPendencias').style.display = pendentes.length
    ? ''
    : 'none';
  document.getElementById('pendenciasTotal').textContent = pendentes.length;
  document.getElementById('pendenciasTodos').checked = false;
  renderizarHtml(document.querySelector('#tablePendencias tbody'), pendentes
    .map(({ f, faltas }) => {
      const selecionavel = faltas.includes('Estabelecimento');
      return `
            <tr>
                <td>${selecionavel ? `<input type="checkbox" class="pendencia-check" value="${f.id}" aria-label="Selecionar ${escapeHtml(f.nome)}">` : ''}</td>
                <td><strong>${escapeHtml(f.nome)}</strong><br><small class="texto-suave">${escapeHtml(f.matricula)}</small></td>
                <td>${faltas.map((x) => `<span class="badge badge-warn">${escapeHtml(x)}</span>`).join(' ')}</td>
                <td><button type="button" class="btn-sm" data-acao="editarFuncionario" data-id="${f.id}">Completar</button></td>
            </tr>`;
    })
    .join(''));
}

function editarFuncionario(id) {
  const f = funcionariosCarregados.find((x) => x.id === id);
  if (!f) return;
  funcionarioEmEdicao = f;
  const ehAdmin = API.getUser().perfil === 'ADMIN';
  const cpf = document.getElementById('e-cpf');
  cpf.value = '';
  cpf.disabled = !!f.cpfMascarado && !ehAdmin;
  document.getElementById('e-cpf-dica').textContent = f.cpfMascarado
    ? `CPF atual: ${f.cpfMascarado}.${ehAdmin ? ' Só preencha para trocar.' : ' Só um administrador altera.'}`
    : '';
  document.getElementById('edicaoNome').textContent = f.nome;
  document.getElementById('e-nome').value = f.nome;
  document.getElementById('e-turno').value = f.turno || '';
  preencherCargoDaEdicao(f);
  document.getElementById('e-carga').value = cargaParaTexto(f.cargaHorariaSemanal);
  jornadaDaEdicao.carregar(f.padraoDeJornada);
  const epd = document.getElementById('e-primeiro-dia');
  epd.max = hojeIso();
  epd.value = f.primeiroDiaDeTrabalho || hojeIso();
  const desde = document.getElementById('e-carga-desde');
  desde.min = hojeIso();
  desde.value = hojeIso();
  const agendada = proximaCargaTexto(f);
  document.getElementById('e-carga-dica').textContent = agendada
    ? `Já agendada${agendada.replace(' ·', ':')}. Os dias anteriores continuam com a jornada da época.`
    : 'A nova carga ou jornada vale a partir da data escolhida (hoje ou depois); os dias anteriores continuam com a da época.';
  // Mostra o perfil atual; se for um que o usuário não pode conceder (ex.: RH vendo um ADMIN), fica sem seleção.
  document.getElementById('e-perfil').value = f.perfil || 'FUNCIONARIO';
  const sel = document.getElementById('e-estabelecimento');
  sel.value = nomeDoEstabelecimento(f.estabelecimentoId)
    ? String(f.estabelecimentoId)
    : '';
  avisarRemocaoDoPadrao();
  const msg = document.getElementById('edicaoMsg');
  msg.textContent = '';
  definirMensagem(msg, '');
  const painel = document.getElementById('painelEdicaoFuncionario');
  exibir(painel, true);
  Acessibilidade.limparErros(painel);
  painel.scrollIntoView({ behavior: Acessibilidade.rolagem(), block: 'center' });
  Acessibilidade.abrirPainel('funcionario', document.getElementById('e-nome'));
}

function fecharEdicaoDeFuncionario() {
  funcionarioEmEdicao = null;
  document.getElementById('painelEdicaoFuncionario').style.display = 'none';
  Acessibilidade.fecharPainel('funcionario');
}

async function vincularSelecionadosEmLote() {
  if (Acessibilidade.travado(document.getElementById('btnVincularLote'))) return;
  const msg = document.getElementById('loteMsg');
  definirMensagem(msg, '');
  const ids = [...document.querySelectorAll('.pendencia-check:checked')].map(
    (c) => parseInt(c.value, 10)
  );
  const estabelecimentoId = parseInt(
    document.getElementById('lote-estabelecimento').value,
    10
  );
  if (!ids.length || Number.isNaN(estabelecimentoId)) {
    msg.textContent = 'Selecione os funcionários e o estabelecimento.';
    msg.classList.add('error');
    if (Number.isNaN(estabelecimentoId)) {
      Acessibilidade.marcarErro(document.getElementById('lote-estabelecimento'), msg);
    }
    if (!ids.length) Acessibilidade.marcarErro(document.querySelector('.pendencia-check'), msg);
    return;
  }
  const btn = document.getElementById('btnVincularLote');
  Acessibilidade.travar(btn, true);
  msg.textContent = 'Vinculando...';
  try {
    const res = await API.patch('/funcionarios/estabelecimento', {
      estabelecimentoId,
      funcionarioIds: ids,
    });
    if (res.ok) {
      const feitos = await res.json();
      msg.textContent = `${feitos.length} funcionário(s) vinculado(s).`;
      msg.classList.add('success');
      await carregarFuncionarios();
    } else {
      msg.textContent = await res.text();
      msg.classList.add('error');
    }
  } catch (e) {
    msg.textContent = 'Erro de conexão.';
    msg.classList.add('error');
  } finally {
    Acessibilidade.travar(btn, false);
  }
}

// A recusa do servidor é só texto: quando ela cita um campo conhecido, o campo fica marcado.
function ligarRecusaDoFuncionario(msg, prefixo) {
  const campos = [
    [/matr[ií]cula|login já em uso/i, 'matricula'],
    [/cpf/i, 'cpf'],
    [/carga/i, 'carga'],
    [/cargo/i, 'cargo'],
    [/estabelecimento/i, 'estabelecimento'],
    [/senha/i, 'senha'],
  ];
  campos.forEach(([padrao, nome]) => {
    if (padrao.test(msg.textContent)) {
      Acessibilidade.marcarErro(document.getElementById(`${prefixo}-${nome}`), msg);
    }
  });
}

async function salvarEdicaoDeFuncionario(e) {
  e.preventDefault();
  if (Acessibilidade.travado(e.target.querySelector('button[type=submit]'))) return;
  if (!funcionarioEmEdicao) return;
  const msg = document.getElementById('edicaoMsg');
  definirMensagem(msg, '');
  const corpo = {};
  const cpf = document.getElementById('e-cpf');
  if (!cpf.disabled && cpf.value.trim()) corpo.cpf = cpf.value.trim();
  const nome = document.getElementById('e-nome').value.trim();
  if (nome && nome !== funcionarioEmEdicao.nome) corpo.nome = nome;
  const turno = document.getElementById('e-turno').value.trim();
  if (turno && turno !== funcionarioEmEdicao.turno) corpo.turno = turno;
  Object.assign(corpo, mudancaDeCargo(funcionarioEmEdicao));
  const estab = document.getElementById('e-estabelecimento').value;
  if (estab) corpo.estabelecimentoId = parseInt(estab, 10);
  // O perfil só vai se mudou: o servidor confere quem pode conceder cada um e protege o último administrador.
  const perfil = document.getElementById('e-perfil').value;
  if (perfil && perfil !== funcionarioEmEdicao.perfil) corpo.perfil = perfil;
  // A carga só vai se mudou ou se foi escolhida outra data: o servidor recusa data no passado.
  const carga = lerCarga(document.getElementById('e-carga').value);
  const cargaDesde = document.getElementById('e-carga-desde').value || hojeIso();
  const emVigor = padraoNaData(funcionarioEmEdicao, cargaDesde);
  const padrao = jornadaDaEdicao.ler(emVigor, cargaDesde);
  if (padrao) {
    // Com padrão a carga é a média do ciclo, calculada pelo servidor.
    if (!mesmoPadrao(padrao, emVigor) || cargaDesde !== hojeIso()) {
      corpo.padraoDeJornada = padrao;
      corpo.cargaVigenteDesde = cargaDesde;
    }
  } else if (
    !Number.isNaN(carga) &&
    (emVigor ||
      carga !== funcionarioEmEdicao.cargaHorariaSemanal ||
      cargaDesde !== hojeIso())
  ) {
    corpo.cargaHorariaSemanal = carga;
    corpo.cargaVigenteDesde = cargaDesde;
    if (emVigor) corpo.removerPadraoDeJornada = true;
  }
  const primeiroDia = document.getElementById('e-primeiro-dia').value;
  if (
    primeiroDia &&
    primeiroDia !== (funcionarioEmEdicao.primeiroDiaDeTrabalho || '')
  ) {
    corpo.primeiroDiaDeTrabalho = primeiroDia;
  }
  if (!Object.keys(corpo).length) {
    msg.textContent =
      'Nada foi alterado.';
    msg.classList.add('error');
    return;
  }
  const btn = e.target.querySelector('button[type=submit]');
  Acessibilidade.travar(btn, true);
  msg.textContent = 'Salvando...';
  try {
    const res = await API.put(`/funcionarios/${funcionarioEmEdicao.id}`, corpo);
    if (res.ok) {
      fecharEdicaoDeFuncionario();
      Acessibilidade.anunciar('Alterações salvas.');
      await carregarFuncionarios();
    } else {
      msg.textContent = await res.text();
      msg.classList.add('error');
      ligarRecusaDoFuncionario(msg, 'e');
    }
  } catch (err) {
    msg.textContent = 'Erro de conexão.';
    msg.classList.add('error');
  } finally {
    Acessibilidade.travar(btn, false);
  }
}

document.addEventListener('DOMContentLoaded', () => {
  const formEdicao = document.getElementById('formEdicaoFuncionario');
  if (!formEdicao) return;
  formEdicao.addEventListener('submit', salvarEdicaoDeFuncionario);
  document
    .getElementById('func-situacao')
    .addEventListener('change', () => carregarFuncionarios());
  jornadaDaEdicao = criarCampoDePadrao(
    document.getElementById('e-padrao'),
    document.getElementById('e-carga')
  );
  jornadaDaEdicao.aoMudar(avisarRemocaoDoPadrao);
  document
    .getElementById('e-carga-desde')
    .addEventListener('change', avisarRemocaoDoPadrao);
  document
    .getElementById('btnCancelarEdicao')
    .addEventListener('click', fecharEdicaoDeFuncionario);
  const cpf = document.getElementById('e-cpf');
  cpf.addEventListener('input', () => {
    cpf.value = formatarCpf(cpf.value);
  });
  document
    .getElementById('btnVincularLote')
    .addEventListener('click', vincularSelecionadosEmLote);
  document.getElementById('pendenciasTodos').addEventListener('change', (ev) => {
    document
      .querySelectorAll('.pendencia-check')
      .forEach((c) => (c.checked = ev.target.checked));
  });
});

// ── ESTABELECIMENTOS (ADMIN) ─────────────────────────────────
let estabelecimentosCarregados = [];
let estabelecimentoEmEdicao = null;

function formatarDocumento(doc) {
  if (!doc) return '';
  if (/^\d{11}$/.test(doc)) return formatarCpf(doc);
  if (doc.length === 14)
    return `${doc.slice(0, 2)}.${doc.slice(2, 5)}.${doc.slice(5, 8)}/${doc.slice(8, 12)}-${doc.slice(12)}`;
  return doc;
}

async function carregarEstabelecimentos() {
  try {
    const res = await API.get('/estabelecimentos?tamanho=100');
    const corpo = document.querySelector('#tableEstabelecimentos tbody');
    if (!res.ok) {
      await mostrarFalhaNaTabela(corpo, 4, res, carregarEstabelecimentos);
      return;
    }
    estabelecimentosCarregados = await res.json();
    if (!estabelecimentosCarregados.length) {
      corpo.replaceChildren(linhaDeEstado(4, 'vazio', 'Nenhum estabelecimento cadastrado. Cadastre o primeiro ao lado.'));
      return;
    }
    renderizarHtml(corpo, estabelecimentosCarregados.map(linhaDeEstabelecimento).join(''));
  } catch (e) {
    console.error(e);
    document.querySelector('#tableEstabelecimentos tbody')
      .replaceChildren(linhaDeEstado(4, 'erro', 'Erro de conexão. Tente de novo.'));
  }
}

function linhaDeEstabelecimento(e) {
  const situacao = e.ativo
    ? '<span class="badge badge-blue">Ativo</span>'
    : '<span class="badge badge-red">Inativo</span>';
  const detalhe = [formatarDocumento(e.documento), e.endereco]
    .filter(Boolean)
    .map(escapeHtml)
    .join(' · ');
  return `
            <tr>
                <td><strong>${escapeHtml(e.nome)}</strong><br><small class="texto-suave">${detalhe}</small></td>
                <td>${situacao}</td>
                <td>${e.nsrAtual > 0 ? e.nsrAtual : 'Nenhuma'}</td>
                <td>
                    <button type="button" class="btn-sm" data-acao="editarEstabelecimento" data-id="${e.id}" aria-label="Editar ${escapeHtml(e.nome)}" title="Editar"><i class="bi bi-pencil"></i></button>
                    <button type="button" class="btn-sm" data-acao="alternarEstabelecimento" data-id="${e.id}" aria-label="${e.ativo ? 'Desativar' : 'Ativar'} ${escapeHtml(e.nome)}" title="${e.ativo ? 'Desativar' : 'Ativar'}"><i class="bi ${e.ativo ? 'bi-toggle-on' : 'bi-toggle-off'}"></i></button>
                </td>
            </tr>`;
}

function editarEstabelecimento(id) {
  const e = estabelecimentosCarregados.find((x) => x.id === id);
  if (!e) return;
  estabelecimentoEmEdicao = e;
  document.getElementById('est-nome').value = e.nome;
  const doc = document.getElementById('est-documento');
  doc.value = formatarDocumento(e.documento);
  // O documento entra no hash de cada marcação: depois da primeira, trocá-lo quebraria a cadeia.
  doc.disabled = e.nsrAtual > 0;
  document.getElementById('est-endereco').value = e.endereco || '';
  document.getElementById('estabFormTitulo').textContent =
    'Editar estabelecimento';
  document.getElementById('btnSalvarEstab').textContent = 'Salvar alterações';
  exibir(document.getElementById('btnCancelarEstab'), true);
  const msg = document.getElementById('estabMsg');
  msg.textContent =
    e.nsrAtual > 0
      ? 'O documento não pode mais ser alterado: já há marcações registradas.'
      : '';
  definirMensagem(msg, '');
  Acessibilidade.abrirPainel('estabelecimento', document.getElementById('est-nome'));
}

function limparFormularioDeEstabelecimento() {
  const cancelou = document.activeElement === document.getElementById('btnCancelarEstab');
  estabelecimentoEmEdicao = null;
  document.getElementById('formEstabelecimento').reset();
  document.getElementById('est-documento').disabled = false;
  document.getElementById('estabFormTitulo').textContent =
    'Novo estabelecimento';
  document.getElementById('btnSalvarEstab').textContent =
    'Cadastrar estabelecimento';
  document.getElementById('btnCancelarEstab').style.display = 'none';
  if (cancelou) Acessibilidade.fecharPainel('estabelecimento');
}

async function alternarEstabelecimento(id) {
  const e = estabelecimentosCarregados.find((x) => x.id === id);
  if (!e) return;
  if (
    e.ativo &&
    !(await confirmarNaTela(
      `Desativar ${e.nome}? Os funcionários vinculados deixam de poder marcar ponto.`,
      'Desativar'
    ))
  )
    return;
  const msg = document.getElementById('estabMsg');
  definirMensagem(msg, '');
  const res = await API.put(`/estabelecimentos/${id}`, { ativo: !e.ativo });
  if (res.ok) {
    msg.textContent = '';
    carregarEstabelecimentos();
  } else {
    msg.textContent = await res.text();
    msg.classList.add('error');
  }
}

document.addEventListener('DOMContentLoaded', () => {
  const form = document.getElementById('formEstabelecimento');
  if (!form) return;
  document
    .getElementById('btnCancelarEstab')
    .addEventListener('click', limparFormularioDeEstabelecimento);
  form.addEventListener('submit', async (ev) => {
    ev.preventDefault();
    const msg = document.getElementById('estabMsg');
    const btn = document.getElementById('btnSalvarEstab');
    if (Acessibilidade.travado(btn)) return;
    const corpo = {
      nome: document.getElementById('est-nome').value.trim(),
      endereco: document.getElementById('est-endereco').value.trim(),
    };
    const doc = document.getElementById('est-documento');
    if (!doc.disabled) corpo.documento = doc.value.trim();
    Acessibilidade.travar(btn, true);
    msg.textContent = 'Salvando...';
    definirMensagem(msg, '');
    try {
      const res = estabelecimentoEmEdicao
        ? await API.put(`/estabelecimentos/${estabelecimentoEmEdicao.id}`, corpo)
        : await API.post('/estabelecimentos', corpo);
      if (res.ok) {
        const salvo = await res.json();
        limparFormularioDeEstabelecimento();
        msg.textContent = `"${salvo.nome}" salvo.`;
        msg.classList.add('success');
        carregarEstabelecimentos();
      } else {
        msg.textContent = await res.text();
        msg.classList.add('error');
      }
    } catch (err) {
      msg.textContent = 'Erro de conexão.';
      msg.classList.add('error');
    } finally {
      Acessibilidade.travar(btn, false);
    }
  });
});

document.addEventListener('DOMContentLoaded', () => {
  const form = document.getElementById('formCadastro');
  if (!form) return;
  const cpd = document.getElementById('c-primeiro-dia');
  if (cpd && !cpd.value) {
    cpd.value = hojeIso();
    cpd.max = hojeIso();
  }
  jornadaDoCadastro = criarCampoDePadrao(
    document.getElementById('c-padrao'),
    document.getElementById('c-carga')
  );
  const cpfInput = document.getElementById('c-cpf');
  cpfInput.addEventListener('input', () => {
    cpfInput.value = formatarCpf(cpfInput.value);
  });
  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    const msgDiv = document.getElementById('cadastroMsg');
    const btn = form.querySelector('button[type=submit]');
    if (Acessibilidade.travado(btn)) return;
    Acessibilidade.travar(btn, true);
    ocultarSenhaGerada();
    msgDiv.textContent = 'Cadastrando...';
    definirMensagem(msgDiv, '');
    try {
      const cargoVal = document.getElementById('c-cargo').value;
      const body = {
        nome: document.getElementById('c-nome').value.trim(),
        matricula: document.getElementById('c-matricula').value.trim(),
        cpf: document.getElementById('c-cpf').value.trim(),
        estabelecimentoId:
          parseInt(document.getElementById('c-estabelecimento').value, 10) ||
          null,
        turno: document.getElementById('c-turno').value.trim(),
        cargaHorariaSemanal:
          lerCarga(document.getElementById('c-carga').value) || 44,
        senha: document.getElementById('c-senha').value || null,
        perfil: document.getElementById('c-perfil').value || 'FUNCIONARIO',
      };
      const cpd = document.getElementById('c-primeiro-dia').value;
      if (cpd) body.primeiroDiaDeTrabalho = cpd;
      const padrao = jornadaDoCadastro.ler(null, cpd || hojeIso());
      if (padrao) {
        body.padraoDeJornada = padrao;
        delete body.cargaHorariaSemanal;
      }
      if (cargoVal) body.cargoId = parseInt(cargoVal, 10);
      const res = await API.post('/funcionarios', body);
      if (res.ok) {
        const f = await res.json();
        msgDiv.textContent = `"${f.nome}" cadastrado com sucesso!`;
        msgDiv.classList.add('success');
        form.reset();
        jornadaDoCadastro.carregar(null);
        document.getElementById('c-turno').value = 'Comercial';
        document.getElementById('c-carga').value = '44';
        document.getElementById('c-cargo').value = '';
        document.getElementById('c-perfil').value = 'FUNCIONARIO';
        carregarFuncionarios();
        if (f.senhaProvisoria) {
          mostrarSenhaGerada(f.nome, f.senhaProvisoria, btn);
        }
      } else {
        msgDiv.textContent = await res.text();
        msgDiv.classList.add('error');
        ligarRecusaDoFuncionario(msgDiv, 'c');
      }
    } catch (e) {
      msgDiv.textContent = 'Erro.';
      msgDiv.classList.add('error');
    } finally {
      Acessibilidade.travar(btn, false);
    }
  });
});

// Senha provisória gerada pelo sistema: aparece só na resposta do cadastro. Fica na tela, nunca em
// localStorage nem em log, e some ao ocultar ou ao cadastrar outra pessoa.
function mostrarSenhaGerada(nome, senha, origem) {
  document.getElementById('senhaGeradaQuem').textContent = nome;
  document.getElementById('senhaGeradaValor').textContent = senha;
  const caixa = document.getElementById('senhaGeradaBox');
  caixa.style.display = 'block';
  caixa.scrollIntoView({ block: 'center' });
  // A caixa começa escondida e o leitor de tela pode ignorá-la: o foco leva até a senha.
  Acessibilidade.abrirPainel('senhaGerada', document.getElementById('btnCopiarSenha'), origem);
}

function ocultarSenhaGerada() {
  document.getElementById('senhaGeradaValor').textContent = '';
  document.getElementById('senhaGeradaBox').style.display = 'none';
}

document.addEventListener('DOMContentLoaded', () => {
  const copiar = document.getElementById('btnCopiarSenha');
  if (!copiar) return;
  copiar.addEventListener('click', async () => {
    const senha = document.getElementById('senhaGeradaValor').textContent;
    try {
      await navigator.clipboard.writeText(senha);
      copiar.textContent = 'Copiada';
    } catch (e) {
      copiar.textContent = 'Selecione e copie à mão';
    }
  });
  document
    .getElementById('btnOcultarSenha')
    .addEventListener('click', () => {
      ocultarSenhaGerada();
      Acessibilidade.fecharPainel('senhaGerada', document.querySelector('#formCadastro [type=submit]'));
      Acessibilidade.anunciar('Senha provisória oculta.');
    });
});

// Aplica a máscara 000.000.000-00 enquanto se digita; o servidor só aceita essa forma ou 11 dígitos.
function formatarCpf(valor) {
  const d = valor.replace(/\D/g, '').slice(0, 11);
  if (d.length <= 3) return d;
  if (d.length <= 6) return `${d.slice(0, 3)}.${d.slice(3)}`;
  if (d.length <= 9) return `${d.slice(0, 3)}.${d.slice(3, 6)}.${d.slice(6)}`;
  return `${d.slice(0, 3)}.${d.slice(3, 6)}.${d.slice(6, 9)}-${d.slice(9)}`;
}

// ── PERMISSÕES (ADMIN) ───────────────────────────────────────
async function carregarPermissoesCrud() {
  const box = document.getElementById('permCrudLista');
  const msg = document.getElementById('permMsg');
  if (!box) return;
  msg.textContent = '';
  definirMensagem(msg, '');
  try {
    const res = await API.get('/permissoes/recursos/FUNCIONARIO_CRUD');
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      mostrarBloco(box, falha.tipo, falha.texto, {
        rotulo: 'Tentar de novo',
        aoClicar: () => carregarPermissoesCrud(),
      });
      msg.textContent = falha.texto;
      definirMensagem(msg, 'error');
      return;
    }
    const data = await res.json();
    if (!(data.todosPerfis || []).length) {
      mostrarBloco(box, 'vazio', 'Nenhum perfil disponível para esta permissão.');
      return;
    }
    const permitidos = new Set(data.perfisPermitidos || []);
    renderizarHtml(box, (data.todosPerfis || [])
      .map((p) => {
        const checked = permitidos.has(p.codigo) ? 'checked' : '';
        const disabled = p.codigo === 'ADMIN' ? 'disabled' : '';
        return `
          <label class="perm-check">
            <input type="checkbox" value="${escapeHtml(p.codigo)}" ${checked} ${disabled} />
            <span>${escapeHtml(p.label)} <small>(${escapeHtml(p.codigo)})</small></span>
          </label>`;
      })
      .join(''));
  } catch (e) {
    mostrarBloco(box, 'erro', 'Erro ao carregar permissões. Tente de novo.');
    msg.textContent = 'Erro ao carregar permissões.';
    definirMensagem(msg, 'error');
  }
}

async function salvarPermissoesCrud() {
  const msg = document.getElementById('permMsg');
  const checks = document.querySelectorAll('#permCrudLista input[type=checkbox]');
  const perfis = Array.from(checks)
    .filter((c) => c.checked)
    .map((c) => c.value);
  if (!perfis.includes('ADMIN')) perfis.push('ADMIN');

  msg.textContent = 'Salvando...';
  definirMensagem(msg, '');
  try {
    const res = await API.put('/permissoes/recursos/FUNCIONARIO_CRUD', { perfis });
    const text = await res.text();
    if (!res.ok) {
      msg.textContent = text || 'Falha ao salvar.';
      definirMensagem(msg, 'error');
      return;
    }
    msg.textContent = 'Permissões atualizadas.';
    definirMensagem(msg, 'success');
    carregarPermissoesCrud();
  } catch (e) {
    msg.textContent = 'Erro de conexão.';
    definirMensagem(msg, 'error');
  }
}

// ── RELATÓRIO ────────────────────────────────────────────────
function limparRelatorioErro() {
  const el = document.getElementById('relatorioMsg');
  if (!el) return;
  el.textContent = '';
  definirMensagem(el, '');
  el.style.display = 'none';
  Acessibilidade.limparErros(document.getElementById('formRelatorio'));
}

function mostrarRelatorioErro(msg) {
  const el = document.getElementById('relatorioMsg');
  if (!el) return;
  el.textContent = msg;
  definirMensagem(el, 'error');
  el.style.display = 'block';
  Acessibilidade.anunciar(msg);
  Acessibilidade.limparErros(document.getElementById('formRelatorio'));
}

function ocultarResultadoRelatorio() {
  const box = document.getElementById('relatorioResult');
  if (box) box.style.display = 'none';
}

function agendarBuscaRelatorio() {
  if (relatorioDebounceTimer) clearTimeout(relatorioDebounceTimer);
  relatorioDebounceTimer = setTimeout(() => buscarRelatorio(), 420);
}

async function buscarRelatorio() {
  const user = API.getUser();
  if (!user) return;

  const filtro = document.getElementById('r-filtro').value;
  let url = `/ponto/resumo?filtro=${encodeURIComponent(filtro)}`;

  if (filtro === 'custom') {
    const dataInicio = document.getElementById('r-dataInicio').value;
    const dataFim = document.getElementById('r-dataFim').value;
    if (!dataInicio || !dataFim) {
      mostrarRelatorioErro('Selecione as datas de início e fim do período.');
      ['r-dataInicio', 'r-dataFim'].map((id) => document.getElementById(id)).filter((c) => !c.value)
        .forEach((c) => Acessibilidade.marcarErro(c, document.getElementById('relatorioMsg')));
      ocultarResultadoRelatorio();
      return;
    }
    url += `&dataInicio=${encodeURIComponent(dataInicio)}&dataFim=${encodeURIComponent(dataFim)}`;
  }

  if (user.perfil === 'ADMIN') {
    const matInput = document.getElementById('r-matricula');
    const matricula = matInput ? matInput.value.trim() : '';
    if (!matricula) {
      mostrarRelatorioErro(
        'Digite a matrícula do funcionário. O relatório atualiza enquanto você digita.'
      );
      Acessibilidade.marcarErro(matInput, document.getElementById('relatorioMsg'));
      ocultarResultadoRelatorio();
      document.querySelector('#tableRelatorio tbody').replaceChildren();
      return;
    }
    url += `&matricula=${encodeURIComponent(matricula)}`;
  }

  limparRelatorioErro();

  try {
    const res = await API.get(url);
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      mostrarRelatorioErro(falha.texto);
      document.getElementById('relatorioMsg').dataset.estado = falha.tipo;
      ocultarResultadoRelatorio();
      document.querySelector('#tableRelatorio tbody').replaceChildren();
      return;
    }
    const text = await res.text();
    let data;
    try {
      data = JSON.parse(text);
    } catch (e) {
      mostrarRelatorioErro('Resposta inválida do servidor.');
      ocultarResultadoRelatorio();
      return;
    }

    document.getElementById('r-nome').textContent = data.nomeFuncionario;
    document.getElementById('r-info').textContent =
      `Turno: ${data.turno} | Carga: ${cargaParaTexto(data.cargaHorariaSemanal)}h/sem`;
    document.getElementById('r-total').textContent =
      data.totalHoras.toFixed(1) + 'h';
    document.getElementById('r-extras').textContent =
      data.horasExtras > 0 ? '+' + data.horasExtras.toFixed(1) + 'h' : '0h';

    const saldoEl = document.getElementById('r-saldo');
    saldoEl.textContent =
      data.saldoBancoHoras > 0
        ? '+' + data.saldoBancoHoras.toFixed(1) + 'h'
        : data.saldoBancoHoras.toFixed(1) + 'h';
    saldoEl.style.color =
      data.saldoBancoHoras >= 0 ? 'var(--success)' : 'var(--danger)';

    const tipoColors = {
      ENTRADA: 'badge-in',
      SAIDA_INTERVALO: 'badge-out',
      RETORNO_INTERVALO: 'badge-blue',
      SAIDA_INTERMEDIARIA: 'badge-warn',
      RETORNO_INTERMEDIARIO: 'badge-blue',
      SAIDA_FINAL: 'badge-out',
    };
    renderizarHtml(document.querySelector('#tableRelatorio tbody'), (
      data.registros || []
    )
      .map(
        (r) => `
            <tr>
                <td>${riscada(r, escapeHtml(r.data))}</td>
                <td>${riscada(r, escapeHtml(r.hora))}</td>
                <td>${riscada(r, `<span class="badge ${tipoColors[r.tipoMarcacao] || ''}">${escapeHtml(r.tipoLabel)}</span>`)}${seloDeInclusao(r)}</td>
                <td class="texto-suave">${celulaDeLocal(r.nomeLocal, r.latitude, r.longitude, r.localizacaoRestrita)}</td>
            </tr>`
      )
      .join(''));
    const corpoDoRelatorio = document.querySelector('#tableRelatorio tbody');
    if (!corpoDoRelatorio.children.length) {
      corpoDoRelatorio.replaceChildren(linhaDeEstado(4, 'vazio', 'Nenhuma marcação neste período. Escolha outro filtro.'));
    }

    mostrarPendenciasDeMarcacao(
      'avisoPendenciasRelatorio',
      data.pendencias,
      'O total de horas deste período não conta esses trechos incompletos.'
    );
    mostrarFeriadosDoPeriodo(data.feriados);
    document.getElementById('relatorioResult').style.display = 'block';
    Acessibilidade.anunciar(`Relatório de ${data.nomeFuncionario} carregado. Total: ${data.totalHoras.toFixed(1)}h.`);
  } catch (e) {
    console.error(e);
    mostrarRelatorioErro('Erro de conexão.');
    ocultarResultadoRelatorio();
  }
}

document.addEventListener('DOMContentLoaded', () => {
  const form = document.getElementById('formRelatorio');
  if (!form) return;
  form.addEventListener('submit', (e) => {
    e.preventDefault();
    if (relatorioDebounceTimer) clearTimeout(relatorioDebounceTimer);
    buscarRelatorio();
  });

  const matInput = document.getElementById('r-matricula');
  if (matInput) {
    matInput.addEventListener('input', () => {
      const u = API.getUser();
      if (!u || u.perfil !== 'ADMIN') return;
      agendarBuscaRelatorio();
    });
  }

  const filtroSel = document.getElementById('r-filtro');
  if (filtroSel) {
    filtroSel.addEventListener('change', () => {
      const isCustom = filtroSel.value === 'custom';
      document.getElementById('customDateRow').style.display = isCustom
        ? 'flex'
        : 'none';
      if (!isCustom) {
        if (relatorioDebounceTimer) clearTimeout(relatorioDebounceTimer);
        buscarRelatorio();
      }
    });
  }
});

let feriadosCarregados = [];

// ── FERIADOS (ADMIN, #148) ───────────────────────────────────
// Os nacionais vêm calculados do servidor e não se removem; os cadastrados têm o botão Remover.
async function abrirFeriados() {
  const ano = document.getElementById('fer-ano');
  if (!ano.value) ano.value = String(new Date().getFullYear());
  await carregarOpcoesDeEstabelecimento();
  const sel = document.getElementById('fer-estabelecimento');
  if (!sel.value && estabelecimentoOpcoes.length) {
    sel.value = String(estabelecimentoOpcoes[0].id);
  }
  carregarFeriados();
}

async function carregarFeriados() {
  const corpo = document.querySelector('#tableFeriados tbody');
  const estabelecimentoId = document.getElementById('fer-estabelecimento').value;
  const ano = parseInt(document.getElementById('fer-ano').value, 10);
  if (!estabelecimentoId || Number.isNaN(ano)) {
    corpo.replaceChildren(linhaDeEstado(4, 'vazio', 'Escolha o estabelecimento e o ano.'));
    return;
  }
  corpo.replaceChildren(linhaDeEstado(4, 'carregando', 'Carregando feriados…'));
  try {
    const res = await API.get(`/feriados?estabelecimentoId=${estabelecimentoId}&ano=${ano}`);
    if (!res.ok) {
      await mostrarFalhaNaTabela(corpo, 4, res, carregarFeriados);
      return;
    }
    const datas = await res.json();
    feriadosCarregados = datas;
    if (!datas.length) {
      corpo.replaceChildren(linhaDeEstado(4, 'vazio', 'Nenhum feriado neste ano. Cadastre o primeiro ao lado.'));
      return;
    }
    renderizarHtml(corpo, datas.map(linhaDeFeriado).join(''));
  } catch (e) {
    console.error(e);
    corpo.replaceChildren(linhaDeEstado(4, 'erro', 'Erro de conexão. Tente de novo.'));
  }
}

function linhaDeFeriado(f) {
  const diaDaSemana = new Date(`${f.data}T12:00:00`).toLocaleDateString('pt-BR', {
    weekday: 'short',
  });
  const tipo =
    f.tipo === 'FERIADO'
      ? '<span class="badge badge-blue">Feriado</span>'
      : '<span class="badge badge-warn">Facultativo</span>';
  const origem = f.nacional ? 'Nacional' : 'Do estabelecimento';
  const acao = f.nacional
    ? '<span class="texto-suave">—</span>'
    : `<button type="button" class="btn-sm" data-acao="removerFeriado" data-id="${f.id}" aria-label="Remover ${escapeHtml(f.nome)}" title="Remover"><i class="bi bi-trash"></i></button>`;
  return `
            <tr>
                <td>${dataBr(f.data)}<br><small class="texto-suave">${escapeHtml(diaDaSemana)}</small></td>
                <td>${escapeHtml(f.nome)}<br><small class="texto-suave">${origem}</small></td>
                <td>${tipo}</td>
                <td>${acao}</td>
            </tr>`;
}

async function removerFeriado(id) {
  const feriado = feriadosCarregados.find((f) => f.id === id);
  const nome = feriado ? feriado.nome : 'este feriado';
  if (!(await confirmarNaTela(
    `Remover ${nome} do calendário? As horas esperadas do dia voltam a contar.`,
    'Remover'
  ))) {
    return;
  }
  try {
    const res = await API.excluir(`/feriados/${id}`);
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      avisarNaTela(falha.texto, 'erro');
    } else {
      avisarNaTela(`${nome} removido do calendário.`, 'success');
    }
  } catch (e) {
    console.error(e);
    avisarNaTela('Erro de conexão. Tente de novo.', 'erro');
  }
  carregarFeriados();
}

document.addEventListener('DOMContentLoaded', () => {
  const form = document.getElementById('formFeriado');
  if (!form) return;
  document.getElementById('fer-estabelecimento').addEventListener('change', carregarFeriados);
  document.getElementById('fer-ano').addEventListener('change', carregarFeriados);
  form.addEventListener('submit', async (ev) => {
    ev.preventDefault();
    const msg = document.getElementById('feriadoMsg');
    const btn = document.getElementById('btnSalvarFeriado');
    if (Acessibilidade.travado(btn)) return;
    definirMensagem(msg, '');
    const corpo = {
      estabelecimentoId: parseInt(document.getElementById('fer-estabelecimento').value, 10),
      data: document.getElementById('fer-data').value,
      nome: document.getElementById('fer-nome').value.trim(),
      tipo: document.getElementById('fer-tipo').value,
    };
    Acessibilidade.travar(btn, true);
    msg.textContent = 'Salvando...';
    try {
      const res = await API.post('/feriados', corpo);
      if (res.ok) {
        msg.textContent = 'Feriado cadastrado.';
        definirMensagem(msg, 'success');
        document.getElementById('fer-data').value = '';
        document.getElementById('fer-nome').value = '';
        // Mostra o ano do feriado cadastrado, para ele aparecer na lista.
        document.getElementById('fer-ano').value = corpo.data.slice(0, 4);
        carregarFeriados();
      } else {
        msg.textContent = await res.text();
        definirMensagem(msg, 'error');
      }
    } catch (e) {
      msg.textContent = 'Erro de conexão.';
      definirMensagem(msg, 'error');
    } finally {
      Acessibilidade.travar(btn, false);
    }
  });
});
