let cancelamentoDeFerias = null;
let consultaDeFerias = 0;
let funcionariosDeFeriasCarregados = false;

function mensagemDeFerias(texto, estado = '') {
  const msg = document.getElementById('feriasMsg');
  msg.textContent = texto;
  definirMensagem(msg, estado);
}

async function abrirFerias() {
  if (!document.getElementById('feriasFuncionario').value) {
    document.querySelector('#tableFerias tbody').replaceChildren(
      linhaDeEstado(4, 'vazio', 'Selecione um colaborador para ver o histórico de férias.')
    );
  }
  if (funcionariosDeFeriasCarregados) return;
  const select = document.getElementById('feriasFuncionario');
  try {
    let pagina = 0;
    let total = 0;
    const opcoes = [new Option('Selecione', '')];
    do {
      const res = await API.get(`/funcionarios?ativo=true&pagina=${pagina}&tamanho=100`);
      if (!res.ok) throw new Error(await motivoDaRecusa(res));
      const lista = await res.json();
      total += lista.length;
      lista.forEach((f) => opcoes.push(new Option(`${f.nome} · ${f.matricula}`, f.id)));
      pagina++;
      if (!lista.length || total >= Number(res.headers.get('X-Total-Count') || total)) break;
    } while (true);
    select.replaceChildren(...opcoes);
    funcionariosDeFeriasCarregados = true;
  } catch (e) {
    const texto = e.message || 'Não foi possível carregar os colaboradores.';
    mensagemDeFerias(texto, 'error');
    document.getElementById('feriasMsg').dataset.estado = /permissão/i.test(texto) ? 'sem-permissao' : 'erro';
  }
}

async function carregarFerias() {
  const id = document.getElementById('feriasFuncionario').value;
  const pedido = ++consultaDeFerias;
  const corpo = document.querySelector('#tableFerias tbody');
  corpo.replaceChildren();
  const tabelaOcorrencias = document.getElementById('tableFeriasOcorrencias');
  const msgOcorrencias = document.getElementById('feriasOcorrenciasMsg');
  tabelaOcorrencias.querySelector('tbody').replaceChildren();
  tabelaOcorrencias.hidden = true;
  msgOcorrencias.textContent = id ? 'Carregando ocorrências…' : 'Selecione um colaborador.';
  cancelarFormularioDeFerias();
  if (!id) {
    corpo.replaceChildren(linhaDeEstado(4, 'vazio', 'Selecione um colaborador para ver o histórico de férias.'));
    return;
  }
  carregarOcorrenciasDeFerias(id, pedido, tabelaOcorrencias, msgOcorrencias);
  corpo.replaceChildren(linhaDeEstado(4, 'carregando', 'Carregando períodos…'));
  try {
    const res = await API.get(`/ferias?funcionarioId=${id}`);
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      if (pedido === consultaDeFerias) {
        corpo.replaceChildren(linhaDeEstado(4, falha.tipo, falha.texto));
        mensagemDeFerias(falha.texto, 'error');
      }
      return;
    }
    const lista = await res.json();
    if (pedido !== consultaDeFerias) return;
    if (!lista.length) {
      corpo.replaceChildren(linhaDeEstado(4, 'vazio', 'Nenhum período cadastrado. Informe as datas ao lado.'));
    } else {
      corpo.replaceChildren();
    }
    lista.forEach((f) => {
      const linha = corpo.insertRow();
      [dataBr(f.inicio), dataBr(f.fim), f.canceladaDesde
        ? `Cancelamento desde ${dataBr(f.canceladaDesde)}` : 'Cadastrado'].forEach((texto) => {
        linha.insertCell().textContent = texto;
      });
      const acao = linha.insertCell();
      if (!f.canceladaDesde) {
        const botao = document.createElement('button');
        botao.type = 'button';
        botao.className = 'btn-sm';
        botao.textContent = 'Cancelar período';
        botao.setAttribute('aria-label', `Cancelar período de ${dataBr(f.inicio)} a ${dataBr(f.fim)}`);
        botao.addEventListener('click', () => abrirCancelamentoDeFerias(f));
        acao.appendChild(botao);
      }
    });
  } catch (e) {
    if (pedido === consultaDeFerias) {
      const msg = document.getElementById('feriasMsg');
      mensagemDeFerias(e.message || 'Erro de conexão.', 'error');
      msg.dataset.estado = /permissão/i.test(e.message || '') ? 'sem-permissao' : 'erro';
    }
  }
}

async function carregarOcorrenciasDeFerias(id, pedido, tabela, mensagem) {
  try {
    const res = await API.get(`/ferias/ocorrencias?funcionarioId=${id}`);
    if (!res.ok) throw new Error(await motivoDaRecusa(res));
    const lista = await res.json();
    if (pedido !== consultaDeFerias) return;
    mensagem.textContent = lista.length ? 'Dias com marcações durante férias.' : 'Nenhuma ocorrência.';
    tabela.hidden = !lista.length;
    lista.forEach((ocorrencia) => {
      const linha = tabela.querySelector('tbody').insertRow();
      linha.insertCell().textContent = dataBr(ocorrencia.data);
      linha.insertCell().textContent = ocorrencia.marcacoes;
    });
  } catch (e) {
    if (pedido === consultaDeFerias) mensagem.textContent = e.message || 'Erro ao carregar ocorrências.';
  }
}

function abrirCancelamentoDeFerias(f) {
  cancelamentoDeFerias = f.id;
  const data = document.getElementById('feriasEfetivo');
  data.min = f.inicio > dataLocalIso(new Date()) ? f.inicio : dataLocalIso(new Date());
  data.max = f.fim;
  data.value = data.min;
  exibir(document.getElementById('formCancelarFerias'), true);
  Acessibilidade.abrirPainel('ferias', data);
}

function cancelarFormularioDeFerias() {
  cancelamentoDeFerias = null;
  const form = document.getElementById('formCancelarFerias');
  const estavaDentro = form.contains(document.activeElement);
  exibir(form, false);
  if (estavaDentro) Acessibilidade.fecharPainel('ferias', document.getElementById('feriasFuncionario'));
}

async function salvarFerias(evento) {
  evento.preventDefault();
  const corpo = {
    funcionarioId: Number(document.getElementById('feriasFuncionario').value),
    inicio: document.getElementById('feriasInicio').value,
    fim: document.getElementById('feriasFim').value,
  };
  await enviarFerias('/ferias', corpo, 'Férias cadastradas.');
}

async function confirmarCancelamentoDeFerias(evento) {
  evento.preventDefault();
  if (cancelamentoDeFerias === null) return;
  const corpo = {
    efetivoDesde: document.getElementById('feriasEfetivo').value,
    motivo: document.getElementById('feriasMotivo').value,
  };
  await enviarFerias(`/ferias/${cancelamentoDeFerias}/cancelamento`, corpo, 'Cancelamento registrado.');
}

async function enviarFerias(caminho, corpo, sucesso) {
  const botoes = document.querySelectorAll('#formFerias button, #formCancelarFerias button');
  if (Acessibilidade.travado(botoes[0])) return;
  botoes.forEach((b) => Acessibilidade.travar(b, true));
  try {
    const res = await API.post(caminho, corpo);
    if (!res.ok) throw new Error(await motivoDaRecusa(res));
    mensagemDeFerias(sucesso, 'success');
    await carregarFerias();
  } catch (e) {
    mensagemDeFerias(e.message || 'Erro de conexão.', 'error');
  } finally {
    botoes.forEach((b) => Acessibilidade.travar(b, false));
  }
}

document.addEventListener('DOMContentLoaded', () => {
  document.getElementById('feriasFuncionario').addEventListener('change', carregarFerias);
  document.getElementById('formFerias').addEventListener('submit', salvarFerias);
  document.getElementById('formCancelarFerias').addEventListener('submit', confirmarCancelamentoDeFerias);
});
