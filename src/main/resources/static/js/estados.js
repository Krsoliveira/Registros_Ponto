// Estados de tela, aviso temporário e confirmação (#100). Texto sempre por textContent.

async function falhaDaResposta(res) {
  const bruto = ((await res.text()) || '').trim();
  if (res.status === 403) {
    const texto =
      bruto && bruto !== 'Acesso negado'
        ? bruto
        : 'Sem permissão para ver estes dados. Peça acesso a um administrador.';
    return { tipo: 'sem-permissao', texto };
  }
  if (res.status === 429) {
    const espera = res.headers.get('Retry-After');
    const prazo = espera && /^\d+$/.test(espera) ? `${espera} segundos` : 'o tempo indicado';
    const inicio = bruto ? `${bruto} ` : '';
    return { tipo: 'limite', texto: `${inicio}Aguarde ${prazo} e tente de novo.` };
  }
  const oQue = bruto || `O servidor respondeu com erro ${res.status}.`;
  return { tipo: 'erro', texto: `${oQue} Tente de novo.` };
}

function linhaDeEstado(colunas, tipo, texto, acao) {
  const linha = document.createElement('tr');
  linha.dataset.estado = tipo;
  if (tipo === 'carregando') linha.setAttribute('aria-busy', 'true');
  const celula = document.createElement('td');
  celula.colSpan = colunas;
  celula.appendChild(conteudoDoEstado(tipo, texto, acao));
  Acessibilidade.anunciarSeVisivel(linha, texto);
  linha.appendChild(celula);
  return linha;
}

function blocoDeEstado(tipo, texto, acao) {
  const bloco = document.createElement('div');
  bloco.className = 'estado-tela';
  bloco.dataset.estado = tipo;
  if (tipo === 'carregando') bloco.setAttribute('aria-busy', 'true');
  else bloco.setAttribute('role', tipo === 'vazio' || tipo === 'parcial' ? 'status' : 'alert');
  bloco.appendChild(conteudoDoEstado(tipo, texto, acao));
  // O alerta já é anunciado ao entrar na página; os demais passam pela região fixa.
  if (bloco.getAttribute('role') !== 'alert') Acessibilidade.anunciarSeVisivel(bloco, texto);
  return bloco;
}

function conteudoDoEstado(tipo, texto, acao) {
  const caixa = document.createElement('div');
  caixa.className = 'estado-conteudo';
  if (tipo === 'carregando') {
    const barra = document.createElement('span');
    barra.className = 'esqueleto';
    barra.setAttribute('aria-hidden', 'true');
    caixa.appendChild(barra);
  }
  const frase = document.createElement('p');
  frase.textContent = texto;
  caixa.appendChild(frase);
  if (acao && acao.rotulo && acao.aoClicar) {
    const botao = document.createElement('button');
    botao.type = 'button';
    botao.className = 'btn-sm';
    botao.textContent = acao.rotulo;
    botao.addEventListener('click', acao.aoClicar);
    caixa.appendChild(botao);
  }
  return caixa;
}

async function mostrarFalhaNaTabela(tbody, colunas, res, recarregar) {
  const falha = await falhaDaResposta(res);
  tbody.replaceChildren(
    linhaDeEstado(
      colunas,
      falha.tipo,
      falha.texto,
      recarregar ? { rotulo: 'Tentar de novo', aoClicar: recarregar } : null
    )
  );
  return falha;
}

function mostrarBloco(alvo, tipo, texto, acao) {
  if (!alvo) return;
  alvo.replaceChildren(blocoDeEstado(tipo, texto, acao));
}

function graficoSemHoras(dados) {
  return !dados || !dados.length || dados.every((h) => !Number(h.horas));
}

function avisarNaTela(texto, estado) {
  const aviso = document.getElementById('avisoTela');
  if (!aviso || !texto) return;
  aviso.textContent = texto;
  aviso.dataset.estado = estado || 'info';
  aviso.hidden = false;
  Acessibilidade.anunciar(texto);
  clearTimeout(avisarNaTela.prazo);
  avisarNaTela.prazo = setTimeout(() => {
    aviso.hidden = true;
    aviso.textContent = '';
  }, 5000);
}

function confirmarNaTela(texto, rotulo) {
  const dialogo = document.getElementById('dialogoConfirmacao');
  const frase = document.getElementById('dialogoTexto');
  const confirmar = document.getElementById('dialogoConfirmar');
  const cancelar = document.getElementById('dialogoCancelar');
  if (!dialogo || !frase || !confirmar || !cancelar) return Promise.resolve(false);
  const origem = Acessibilidade.lembrar(document.activeElement);
  frase.textContent = texto;
  confirmar.textContent = rotulo || 'Confirmar';
  return new Promise((resolve) => {
    const fechar = (aceitou) => {
      dialogo.close();
      confirmar.removeEventListener('click', aceitar);
      cancelar.removeEventListener('click', recusar);
      dialogo.removeEventListener('cancel', recusar);
      Acessibilidade.focar(Acessibilidade.reencontrar(origem) || document.getElementById('pageTitle'));
      resolve(aceitou);
    };
    const aceitar = () => fechar(true);
    const recusar = () => fechar(false);
    confirmar.addEventListener('click', aceitar);
    cancelar.addEventListener('click', recusar);
    dialogo.addEventListener('cancel', recusar);
    dialogo.showModal();
    cancelar.focus();
  });
}

async function duranteEnvio(botao, texto, acao) {
  if (!botao || botao.disabled || Acessibilidade.travado(botao)) return;
  const anterior = botao.textContent;
  Acessibilidade.travar(botao, true);
  botao.textContent = texto;
  try {
    await acao();
  } finally {
    Acessibilidade.travar(botao, false);
    botao.textContent = anterior;
  }
}
