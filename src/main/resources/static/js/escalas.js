// ── ESCALAS POR ESTABELECIMENTO (#179) ───────────────────────
// A escala não muda de estabelecimento: na edição o campo fica travado. Quem valida horários, nome
// repetido e permissão é o servidor; a tela só mostra a recusa junto do formulário.
let escalasCarregadas = [];
let escalaEmEdicao = null;
// Trocar de estabelecimento com a lista anterior ainda a caminho: só a última resposta vale.
let pedidoDeEscalas = 0;

async function abrirEscalas() {
  cancelarEdicaoDeEscala();
  linhaUnicaDeEscalas('Carregando...');
  await carregarOpcoesDeEstabelecimento();
  const select = document.getElementById('esc-estabelecimento');
  if (!select.value && estabelecimentoOpcoes.length) {
    select.value = String(estabelecimentoOpcoes[0].id);
  }
  carregarEscalas();
}

function linhaUnicaDeEscalas(texto, tipo = 'vazio') {
  const corpo = document.querySelector('#tableEscalas tbody');
  const estado = texto.startsWith('Carregando') ? 'carregando' : tipo;
  corpo.replaceChildren(linhaDeEstado(4, estado, texto));
}

// Só o 400 traz um texto escrito para a pessoa; os demais erros ganham uma frase própria.
async function motivoDaRecusa(res) {
  if (res.status === 400) return res.text();
  if (res.status === 403) return 'Você não tem permissão para esta operação.';
  if (res.status === 429) {
    const espera = res.headers.get('Retry-After');
    const prazo = espera && /^\d+$/.test(espera) ? `${espera} segundos` : 'o tempo indicado';
    return `Muitas tentativas. Aguarde ${prazo} e tente de novo.`;
  }
  const bruto = ((await res.text()) || '').trim();
  return bruto
    ? `${bruto} Tente de novo.`
    : `Não foi possível concluir (erro ${res.status}). Tente de novo.`;
}

async function carregarEscalas() {
  const pedido = ++pedidoDeEscalas;
  const estabelecimentoId = document.getElementById('esc-estabelecimento').value;
  escalasCarregadas = [];
  if (!estabelecimentoId) {
    linhaUnicaDeEscalas('Escolha o estabelecimento.');
    return;
  }
  linhaUnicaDeEscalas('Carregando...');
  try {
    const res = await API.get(`/escalas?estabelecimentoId=${estabelecimentoId}`);
    const resultado = res.ok ? await res.json() : await motivoDaRecusa(res);
    if (pedido !== pedidoDeEscalas) return;
    if (!res.ok) {
      const tipo = res.status === 403 ? 'sem-permissao' : res.status === 429 ? 'limite' : 'erro';
      linhaUnicaDeEscalas(resultado, tipo);
      return;
    }
    escalasCarregadas = resultado;
    if (!escalasCarregadas.length) {
      linhaUnicaDeEscalas('Nenhuma escala ativa neste estabelecimento. Cadastre a primeira ao lado.');
      return;
    }
    renderizarHtml(document.querySelector('#tableEscalas tbody'), escalasCarregadas
      .map(linhaDeEscala)
      .join(''));
  } catch (e) {
    console.error(e);
    if (pedido === pedidoDeEscalas) linhaUnicaDeEscalas('Erro de conexão. Tente de novo.', 'erro');
  }
}

function linhaDeEscala(escala) {
  const nome = escapeHtml(escala.nome);
  return `
            <tr>
                <td>${nome}</td>
                <td>${horaCurta(escala.entrada)} às ${horaCurta(escala.saidaFinal)}</td>
                <td>${horaCurta(escala.saidaIntervalo)} às ${horaCurta(escala.retornoIntervalo)}</td>
                <td class="acoes-da-linha">
                    <button type="button" class="btn-sm" data-acao="editarEscala" data-id="${escala.id}" aria-label="Editar ${nome}" title="Editar"><i class="bi bi-pencil"></i></button>
                    <button type="button" class="btn-sm" data-acao="desativarEscala" data-id="${escala.id}" aria-label="Desativar ${nome}" title="Desativar"><i class="bi bi-slash-circle"></i></button>
                </td>
            </tr>`;
}

const CAMPOS_DE_HORARIO = {
  entrada: 'esc-entrada',
  saidaIntervalo: 'esc-saida-intervalo',
  retornoIntervalo: 'esc-retorno',
  saidaFinal: 'esc-saida',
};

function mostrarModoDaEscala(editando) {
  document.getElementById('tituloEscalaForm').textContent = editando ? 'Editar escala' : 'Nova escala';
  document.getElementById('btnSalvarEscala').textContent = editando
    ? 'Salvar alterações'
    : 'Cadastrar escala';
  document.getElementById('esc-estabelecimento').disabled = editando;
  exibir(document.getElementById('btnCancelarEscala'), editando);
}

function limparCamposDaEscala() {
  ['esc-nome', ...Object.values(CAMPOS_DE_HORARIO)].forEach((id) => {
    document.getElementById(id).value = '';
  });
}

function avisarSobreEscala(texto, estado) {
  const msg = document.getElementById('escalaMsg');
  msg.textContent = texto;
  definirMensagem(msg, estado);
}

function editarEscala(id) {
  const escala = escalasCarregadas.find((e) => e.id === id);
  if (!escala) return;
  escalaEmEdicao = id;
  document.getElementById('esc-nome').value = escala.nome;
  Object.entries(CAMPOS_DE_HORARIO).forEach(([campo, elemento]) => {
    document.getElementById(elemento).value = horaCurta(escala[campo]);
  });
  avisarSobreEscala('', '');
  mostrarModoDaEscala(true);
  Acessibilidade.abrirPainel('escala', document.getElementById('esc-nome'));
}

function cancelarEdicaoDeEscala() {
  const cancelou = document.activeElement === document.getElementById('btnCancelarEscala');
  if (escalaEmEdicao !== null) limparCamposDaEscala();
  escalaEmEdicao = null;
  avisarSobreEscala('', '');
  mostrarModoDaEscala(false);
  if (cancelou) Acessibilidade.fecharPainel('escala');
}

async function salvarEscala(evento) {
  evento.preventDefault();
  const botao = document.getElementById('btnSalvarEscala');
  if (Acessibilidade.travado(botao)) return;
  const editando = escalaEmEdicao;
  const corpo = { nome: document.getElementById('esc-nome').value.trim() };
  Object.entries(CAMPOS_DE_HORARIO).forEach(([campo, elemento]) => {
    corpo[campo] = document.getElementById(elemento).value;
  });
  if (editando === null) {
    corpo.estabelecimentoId = Number(document.getElementById('esc-estabelecimento').value);
  }
  Acessibilidade.travar(botao, true);
  avisarSobreEscala('Salvando...', '');
  try {
    const res =
      editando === null
        ? await API.post('/escalas', corpo)
        : await API.put(`/escalas/${editando}`, corpo);
    if (!res.ok) {
      avisarSobreEscala(await motivoDaRecusa(res), 'error');
      return;
    }
    escalaEmEdicao = null;
    limparCamposDaEscala();
    mostrarModoDaEscala(false);
    avisarSobreEscala(editando === null ? 'Escala cadastrada.' : 'Escala atualizada.', 'success');
    carregarEscalas();
  } catch (e) {
    console.error(e);
    avisarSobreEscala('Erro de conexão.', 'error');
  } finally {
    Acessibilidade.travar(botao, false);
  }
}

async function desativarEscala(id) {
  const escala = escalasCarregadas.find((e) => e.id === id);
  if (!escala) return;
  if (!(await confirmarNaTela(
    `Desativar a escala ${escala.nome}? Ela deixa de aparecer para os funcionários e não há como reativar pela tela.`,
    'Desativar'
  ))) {
    return;
  }
  try {
    const res = await API.patch(`/escalas/${id}/desativar`);
    if (res.ok) {
      if (escalaEmEdicao === id) cancelarEdicaoDeEscala();
      avisarSobreEscala('Escala desativada.', 'success');
    } else {
      avisarSobreEscala(await motivoDaRecusa(res), 'error');
    }
  } catch (e) {
    console.error(e);
    avisarSobreEscala('Erro de conexão.', 'error');
  }
  carregarEscalas();
}

document.addEventListener('DOMContentLoaded', () => {
  const formulario = document.getElementById('formEscala');
  if (!formulario) return;
  formulario.addEventListener('submit', salvarEscala);
  document.getElementById('btnCancelarEscala').addEventListener('click', cancelarEdicaoDeEscala);
  document.getElementById('esc-estabelecimento').addEventListener('change', () => {
    avisarSobreEscala('', '');
    carregarEscalas();
  });
});
