// ── TRATAMENTO DE MARCAÇÕES PELO RH (#165) ───────────────────
// O RH desconsidera, substitui ou inclui marcações de outra pessoa. Quem decide é o servidor; a tela
// ajuda a escolher, mostra o que vai acontecer antes de gravar (não há desfazer) e exibe a recusa.
// Texto sempre por textContent.
const MINIMO_DO_MOTIVO = 10;
const MAXIMO_DE_ALVOS = 6;
const TAMANHO_DA_PAGINA_DE_NOMES = 200;
const TAMANHO_DA_PAGINA_DE_MARCACOES = 50;

// Trocar de funcionário com a lista anterior ainda a caminho: só a última resposta vale.
let pedidoDeMarcacoes = 0;
let marcacoesParaTratar = [];
let paginaDeMarcacoes = 0;
const alvosSelecionados = new Map();

function chaveDaMarcacao(m) {
  return `${m.origem}:${m.id}`;
}

function atualizarSelecaoDeTratamento() {
  document.getElementById('tratamentoSelecionadas').textContent =
    `${alvosSelecionados.size} de ${MAXIMO_DE_ALVOS} selecionadas`;
  document.getElementById('tratamentoLimparSelecao').disabled = !alvosSelecionados.size;
}

function atualizarPaginacaoDeMarcacoes(total, carregando = false) {
  const anterior = document.getElementById('tratamentoAnterior');
  const proxima = document.getElementById('tratamentoProxima');
  const texto = document.getElementById('tratamentoPagina');
  const paginas = Math.ceil(total / TAMANHO_DA_PAGINA_DE_MARCACOES);
  anterior.disabled = carregando || paginaDeMarcacoes === 0;
  proxima.disabled = carregando || paginaDeMarcacoes + 1 >= paginas;
  texto.textContent = carregando ? 'Carregando…' : total
    ? `Página ${paginaDeMarcacoes + 1} de ${paginas} · ${total} marcações`
    : 'Nenhuma marcação.';
}

// O menu só aparece com a permissão E a chave ligada: as duas são conferidas de novo no servidor.
async function mostrarMenuDeTratamento() {
  let visivel = false;
  if (recursosUsuario.includes('TRATAR_MARCACAO')) {
    try {
      const res = await API.get('/ponto/tipos-disponiveis');
      visivel = res.ok && (await res.json()).tratamentoDeMarcacaoHabilitado === true;
    } catch (e) {
      console.error(e);
    }
  }
  document.querySelectorAll('.tratamento-only').forEach((el) => exibir(el, visivel));
}

async function abrirTratamento() {
  limparFormularioDeTratamento();
  mostrarMensagemDeTratamento('', null);
  listaUnicaDeMarcacoes('Escolha o funcionário.');
  const campoData = hojeEMaisAntigo();
  document.getElementById('tratamentoDias').textContent = String(campoData.dias);
  await carregarNomesParaTratar();
}

function hojeEMaisAntigo() {
  const dias = 30;
  const hoje = new Date();
  const maisAntigo = new Date();
  maisAntigo.setDate(hoje.getDate() - dias);
  return { dias, maximo: dataLocalIso(hoje), minimo: dataLocalIso(maisAntigo) };
}

async function carregarNomesParaTratar() {
  const select = document.getElementById('tratamentoFuncionario');
  const escolhida = select.value;
  select.replaceChildren(new Option('Carregando...', ''));
  try {
    const todos = [];
    let total = 1;
    for (let pagina = 0; todos.length < total; pagina += 1) {
      const res = await API.get(
        `/funcionarios?pagina=${pagina}&tamanho=${TAMANHO_DA_PAGINA_DE_NOMES}`
      );
      if (!res.ok) {
        select.replaceChildren(new Option('—', ''));
        const motivo = await motivoDaRecusa(res);
        mostrarMensagemDeTratamento(motivo, 'error');
        document.getElementById('tratamentoMsg').dataset.estado =
          res.status === 403 ? 'sem-permissao' : 'erro';
        return;
      }
      const lote = await res.json();
      if (!lote.length) break;
      todos.push(...lote);
      total = parseInt(res.headers.get('X-Total-Count') || String(todos.length), 10);
    }
    const eu = API.getUser().matricula;
    select.replaceChildren(
      new Option('— Selecione —', ''),
      ...todos
        .filter((f) => f.matricula !== eu)
        .sort((a, b) => a.nome.localeCompare(b.nome, 'pt-BR'))
        .map(
          (f) =>
            new Option(`${f.nome} (${f.matricula})${f.ativo ? '' : ' — inativo'}`, f.matricula)
        )
    );
    select.value = escolhida;
    if (select.value) carregarMarcacoesParaTratar();
    else select.value = '';
  } catch (e) {
    console.error(e);
    select.replaceChildren(new Option('—', ''));
    mostrarMensagemDeTratamento('Erro de conexão.', 'error');
  }
}

function listaUnicaDeMarcacoes(texto, tipo) {
  const estado = tipo || (texto.startsWith('Carregando') ? 'carregando' : 'vazio');
  document.querySelector('#tableTratamento tbody').replaceChildren(linhaDeEstado(4, estado, texto));
}

async function carregarMarcacoesParaTratar(pagina = 0) {
  const pedido = ++pedidoDeMarcacoes;
  const matricula = document.getElementById('tratamentoFuncionario').value;
  paginaDeMarcacoes = pagina;
  marcacoesParaTratar = [];
  esconderPrevia();
  if (!matricula) {
    listaUnicaDeMarcacoes('Escolha o funcionário.');
    atualizarPaginacaoDeMarcacoes(0);
    document.getElementById('tratamentoPagina').textContent = 'Escolha o funcionário.';
    return;
  }
  listaUnicaDeMarcacoes('Carregando...');
  atualizarPaginacaoDeMarcacoes(0, true);
  try {
    const res = await API.get(
      `/ponto/tratamentos/marcacoes?matricula=${encodeURIComponent(matricula)}&pagina=${pagina}&tamanho=${TAMANHO_DA_PAGINA_DE_MARCACOES}`
    );
    const resultado = res.ok ? await res.json() : await motivoDaRecusa(res);
    if (pedido !== pedidoDeMarcacoes) return;
    if (!res.ok) {
      const tipo = res.status === 403 ? 'sem-permissao' : res.status === 429 ? 'limite' : 'erro';
      listaUnicaDeMarcacoes(resultado, tipo);
      atualizarPaginacaoDeMarcacoes(0);
      document.getElementById('tratamentoPagina').textContent = 'Não foi possível carregar a página.';
      return;
    }
    atualizarPaginacaoDeMarcacoes(Number(res.headers.get('X-Total-Count') || resultado.length));
    marcacoesParaTratar = resultado;
    if (!resultado.length) {
      listaUnicaDeMarcacoes('Nenhuma marcação nos últimos 30 dias.');
      return;
    }
    document
      .querySelector('#tableTratamento tbody')
      .replaceChildren(...resultado.map(linhaDeMarcacaoParaTratar));
  } catch (e) {
    console.error(e);
    if (pedido === pedidoDeMarcacoes) {
      listaUnicaDeMarcacoes('Erro de conexão. Tente de novo.', 'erro');
      atualizarPaginacaoDeMarcacoes(0);
      document.getElementById('tratamentoPagina').textContent = 'Erro ao carregar a página.';
    }
  }
}

function dataEHora(iso) {
  const [data, hora] = iso.split('T');
  const [ano, mes, dia] = data.split('-');
  return `${dia}/${mes}/${ano} ${hora.slice(0, 5)}`;
}

function textoEm(elemento, texto) {
  const no = document.createElement(elemento);
  no.textContent = texto;
  return no;
}

function selo(classe, texto) {
  const no = textoEm('span', texto);
  no.className = `badge ${classe}`;
  return no;
}

function linhaDeMarcacaoParaTratar(m, indice) {
  const linha = document.createElement('tr');
  const escolha = document.createElement('td');
  const quando = document.createElement('td');
  const tipo = document.createElement('td');
  const situacao = document.createElement('td');
  if (m.desconsiderada) {
    escolha.textContent = '—';
    quando.appendChild(textoEm('del', dataEHora(m.horaMarcacao)));
    tipo.appendChild(textoEm('del', m.tipoLabel));
    situacao.append(
      selo('badge-desconsiderada', 'Desconsiderada'),
      document.createElement('br'),
      textoEm('small', `Motivo: ${m.motivoDaDesconsideracao}`)
    );
  } else {
    const caixa = document.createElement('input');
    caixa.type = 'checkbox';
    caixa.className = 'tratamento-alvo';
    caixa.dataset.indice = String(indice);
    caixa.checked = alvosSelecionados.has(chaveDaMarcacao(m));
    caixa.setAttribute(
      'aria-label',
      `Desconsiderar ${m.tipoLabel} de ${dataEHora(m.horaMarcacao)}`
    );
    escolha.appendChild(caixa);
    quando.textContent = dataEHora(m.horaMarcacao);
    tipo.textContent = m.tipoLabel;
    situacao.textContent = 'Conta nas horas';
  }
  if (m.origem === 'INCLUSAO') tipo.append(' ', selo('badge-warn', 'Incluída'));
  linha.append(escolha, quando, tipo, situacao);
  return linha;
}

function alvosEscolhidos() {
  return [...alvosSelecionados.values()];
}

function adicionarLinhaDeTratamento() {
  const linhas = document.getElementById('tratamentoLinhas');
  if (linhas.children.length >= MAXIMO_DE_LINHAS_DE_INCLUSAO) return;
  const periodo = hojeEMaisAntigo();
  const linha = document.createElement('div');
  linha.className = 'tratamento-linha';
  const data = document.createElement('input');
  data.type = 'date';
  data.className = 'tratamento-data';
  data.min = periodo.minimo;
  data.max = periodo.maximo;
  data.setAttribute('aria-label', 'Dia da marcação a incluir');
  const tipo = document.createElement('select');
  tipo.className = 'tratamento-tipo';
  tipo.setAttribute('aria-label', 'Tipo da marcação a incluir');
  tipo.append(...TIPOS_DE_INCLUSAO.map(([valor, rotulo]) => new Option(rotulo, valor)));
  const hora = document.createElement('input');
  hora.type = 'time';
  hora.className = 'tratamento-hora';
  hora.setAttribute('aria-label', 'Horário da marcação a incluir');
  const remover = document.createElement('button');
  remover.type = 'button';
  remover.className = 'btn-cancelar inclusao-remover';
  remover.setAttribute('aria-label', 'Tirar esta marcação');
  const icone = document.createElement('i');
  icone.className = 'bi bi-x-lg';
  icone.setAttribute('aria-hidden', 'true');
  remover.appendChild(icone);
  remover.addEventListener('click', () => {
    linha.remove();
    atualizarBotaoDeMaisLinha();
    esconderPrevia();
    Acessibilidade.focar(document.getElementById('btnMaisLinhaDeTratamento'));
  });
  linha.append(data, tipo, hora, remover);
  linhas.appendChild(linha);
  atualizarBotaoDeMaisLinha();
  esconderPrevia();
  Acessibilidade.focar(data);
}

function atualizarBotaoDeMaisLinha() {
  document.getElementById('btnMaisLinhaDeTratamento').disabled =
    document.getElementById('tratamentoLinhas').children.length >= MAXIMO_DE_LINHAS_DE_INCLUSAO;
}

// Monta o pedido a partir da tela; devolve { erro } quando falta algo que dá para avisar aqui mesmo.
function pedidoDeTratamento() {
  const matricula = document.getElementById('tratamentoFuncionario').value;
  if (!matricula) return { erro: 'Escolha o funcionário.', campo: document.getElementById('tratamentoFuncionario') };
  const alvos = alvosEscolhidos();
  if (alvos.length > MAXIMO_DE_ALVOS) {
    return { erro: `No máximo ${MAXIMO_DE_ALVOS} marcações por pedido.` };
  }
  const incluir = [];
  for (const linha of document.querySelectorAll('.tratamento-linha')) {
    const data = linha.querySelector('.tratamento-data').value;
    const hora = linha.querySelector('.tratamento-hora').value;
    if (!data || !hora) return {
        erro: 'Preencha o dia e o horário de cada marcação a incluir.',
        campo: linha.querySelector(data ? '.tratamento-hora' : '.tratamento-data'),
      };
    incluir.push({
      tipoMarcacao: linha.querySelector('.tratamento-tipo').value,
      dataHora: `${data}T${hora}`,
    });
  }
  if (!alvos.length && !incluir.length) {
    return { erro: 'Marque o que desconsiderar ou acrescente uma marcação a incluir.' };
  }
  const motivo = document.getElementById('tratamentoMotivo').value.trim();
  if (motivo.length < MINIMO_DO_MOTIVO) {
    return {
      erro: `O motivo precisa ter ao menos ${MINIMO_DO_MOTIVO} caracteres.`,
      campo: document.getElementById('tratamentoMotivo'),
    };
  }
  return {
    alvos,
    corpo: {
      matricula,
      desconsiderar: alvos.map((m) => ({ origem: m.origem, id: m.id })),
      incluir,
      motivo,
    },
  };
}

function nomeDaAcao(corpo) {
  if (!corpo.incluir.length) return 'Desconsiderar';
  return corpo.desconsiderar.length ? 'Substituir' : 'Só incluir';
}

function listaDaPrevia(titulo, itens) {
  const lista = document.createElement('ul');
  lista.append(...itens.map((texto) => textoEm('li', texto)));
  return [textoEm('strong', titulo), lista];
}

function conferirTratamento(evento) {
  evento.preventDefault();
  esconderPrevia();
  const pedido = pedidoDeTratamento();
  if (pedido.erro) {
    mostrarMensagemDeTratamento(pedido.erro, 'error');
    Acessibilidade.marcarErro(pedido.campo, document.getElementById('tratamentoMsg'));
    return;
  }
  mostrarMensagemDeTratamento('', null);
  const select = document.getElementById('tratamentoFuncionario');
  const partes = [
    textoEm('h3', `${nomeDaAcao(pedido.corpo)}: ${select.selectedOptions[0].textContent}`),
  ];
  partes[0].className = 'subtitulo';
  if (pedido.alvos.length) {
    partes.push(
      ...listaDaPrevia(
        'Deixam de contar:',
        pedido.alvos.map((m) => `${m.tipoLabel} de ${dataEHora(m.horaMarcacao)}`)
      )
    );
  }
  if (pedido.corpo.incluir.length) {
    const rotulos = Object.fromEntries(TIPOS_DE_INCLUSAO);
    partes.push(
      ...listaDaPrevia(
        'Passam a contar:',
        pedido.corpo.incluir.map((m) => `${rotulos[m.tipoMarcacao]} de ${dataEHora(m.dataHora)}`)
      )
    );
  }
  partes.push(
    textoEm('p', `Motivo: ${pedido.corpo.motivo}`),
    textoEm('p', 'Depois de gravado, não dá para desfazer nem apagar.')
  );
  document.getElementById('tratamentoResumo').replaceChildren(...partes);
  const previa = document.getElementById('tratamentoPrevia');
  exibir(previa, true);
  document.getElementById('btnConfirmarTratamento').focus();
}

function esconderPrevia() {
  const previa = document.getElementById('tratamentoPrevia');
  const estavaDentro = previa.contains(document.activeElement);
  exibir(previa, false);
  if (estavaDentro) Acessibilidade.focar(document.querySelector('#formTratamento [type=submit]'));
}

async function confirmarTratamento() {
  if (Acessibilidade.travado(document.getElementById('btnConfirmarTratamento'))) return;
  // O pedido é montado de novo na hora do envio: o que vai é o que está na tela.
  const pedido = pedidoDeTratamento();
  if (pedido.erro) {
    esconderPrevia();
    mostrarMensagemDeTratamento(pedido.erro, 'error');
    return;
  }
  const botao = document.getElementById('btnConfirmarTratamento');
  Acessibilidade.travar(botao, true);
  try {
    const res = await API.post('/ponto/tratamentos', pedido.corpo);
    if (!res.ok) {
      esconderPrevia();
      mostrarMensagemDeTratamento(await motivoDaRecusa(res), 'error');
      return;
    }
    limparFormularioDeTratamento();
    mostrarMensagemDeTratamento('Tratamento gravado e registrado na trilha.', 'success');
    carregarMarcacoesParaTratar();
  } catch (e) {
    console.error(e);
    // Sem resposta não se sabe se gravou: a lista é recarregada para mostrar o que vale.
    esconderPrevia();
    mostrarMensagemDeTratamento('Erro de conexão. Confira a lista antes de tentar de novo.', 'error');
    carregarMarcacoesParaTratar();
  } finally {
    Acessibilidade.travar(botao, false);
  }
}

function mostrarMensagemDeTratamento(texto, estado) {
  const msg = document.getElementById('tratamentoMsg');
  msg.textContent = texto;
  definirMensagem(msg, estado);
  exibir(msg, texto !== '');
  Acessibilidade.anunciar(texto);
}

function atualizarContadorDoMotivo() {
  const tamanho = document.getElementById('tratamentoMotivo').value.trim().length;
  document.getElementById('tratamentoContador').textContent = `${tamanho}/500`;
}

function limparFormularioDeTratamento() {
  alvosSelecionados.clear();
  atualizarSelecaoDeTratamento();
  document.getElementById('tratamentoLinhas').replaceChildren();
  document.getElementById('tratamentoMotivo').value = '';
  atualizarContadorDoMotivo();
  atualizarBotaoDeMaisLinha();
  esconderPrevia();
}

document.addEventListener('DOMContentLoaded', () => {
  const formulario = document.getElementById('formTratamento');
  formulario.addEventListener('submit', conferirTratamento);
  // Qualquer mudança invalida a prévia: confirma-se só o que foi conferido.
  formulario.addEventListener('input', esconderPrevia);
  document.getElementById('tableTratamento').addEventListener('change', (evento) => {
    const caixa = evento.target.closest('.tratamento-alvo');
    if (!caixa) return;
    const marcacao = marcacoesParaTratar[Number(caixa.dataset.indice)];
    if (!marcacao) return;
    const chave = chaveDaMarcacao(marcacao);
    if (caixa.checked && alvosSelecionados.size >= MAXIMO_DE_ALVOS) {
      caixa.checked = false;
      mostrarMensagemDeTratamento(`No máximo ${MAXIMO_DE_ALVOS} marcações por pedido.`, 'error');
    } else if (caixa.checked) {
      alvosSelecionados.set(chave, marcacao);
    } else {
      alvosSelecionados.delete(chave);
    }
    atualizarSelecaoDeTratamento();
    esconderPrevia();
  });
  document.getElementById('tratamentoAnterior').addEventListener('click', () => carregarMarcacoesParaTratar(paginaDeMarcacoes - 1));
  document.getElementById('tratamentoProxima').addEventListener('click', () => carregarMarcacoesParaTratar(paginaDeMarcacoes + 1));
  document.getElementById('tratamentoLimparSelecao').addEventListener('click', () => {
    alvosSelecionados.clear();
    document.querySelectorAll('.tratamento-alvo').forEach((caixa) => { caixa.checked = false; });
    atualizarSelecaoDeTratamento();
    esconderPrevia();
  });
  document.getElementById('tratamentoMotivo').addEventListener('input', atualizarContadorDoMotivo);
  document
    .getElementById('tratamentoFuncionario')
    .addEventListener('change', () => {
      limparFormularioDeTratamento();
      mostrarMensagemDeTratamento('', null);
      carregarMarcacoesParaTratar();
    });
});
