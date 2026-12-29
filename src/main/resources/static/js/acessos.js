// Acesso das pessoas e das contas na tela de funcionários (#230): desativar, reativar e gerar senha.
// Quem decide o que cada perfil pode é o servidor; a recusa dele aparece na tela.

function mensagemDosFuncionarios(texto) {
  const msg = document.getElementById('funcMsg');
  msg.textContent = texto;
  definirMensagem(msg, texto ? 'error' : '');
}

// O servidor responde só "Acesso negado" no 403: a tela diz de quem é a permissão.
async function recusaDeAcesso(res, padrao) {
  if (res.status === 403) return 'Somente um administrador pode fazer isso com esta conta.';
  return (await res.text()) || padrao;
}

function botaoDaLinha(acao, id, icone, rotulo) {
  return `<button type="button" class="btn-sm" data-acao="${acao}" data-id="${id}" aria-label="${escapeHtml(rotulo)}" title="${escapeHtml(rotulo)}"><i class="bi ${icone}"></i></button>`;
}

function acoesDaLinha(f) {
  const editar = botaoDaLinha('editarFuncionario', f.id, 'bi-pencil', `Editar ${f.nome}`);
  if (!f.ativo) {
    return editar + botaoDaLinha('alternarAcesso', f.id, 'bi-person-check', `Reativar ${f.nome}`);
  }
  return (
    editar +
    botaoDaLinha('gerarSenhaDaLinha', f.id, 'bi-key', `Gerar senha provisória para ${f.nome}`) +
    botaoDaLinha('alternarAcesso', f.id, 'bi-person-slash', `Desativar ${f.nome}`)
  );
}

async function alternarAcesso(id) {
  const f = funcionariosCarregados.find((x) => x.id === id);
  if (!f) return;
  const pergunta = f.ativo
    ? `Desativar ${f.nome}? A pessoa deixa de entrar no sistema e de marcar ponto. O histórico é mantido.`
    : `Reativar ${f.nome}? A pessoa volta a entrar e a marcar ponto com a senha que já tinha.`;
  if (!(await confirmarNaTela(pergunta, f.ativo ? 'Desativar' : 'Reativar'))) return;
  mensagemDosFuncionarios('');
  try {
    const res = await API.patch(`/funcionarios/${id}/${f.ativo ? 'desativar' : 'ativar'}`);
    if (!res.ok) {
      mensagemDosFuncionarios(await recusaDeAcesso(res, 'Não foi possível alterar o acesso.'));
      return;
    }
    await carregarFuncionarios();
  } catch (e) {
    mensagemDosFuncionarios('Erro de conexão. Verifique o servidor.');
  }
}

/** Confirma, gera e mostra a senha uma única vez. Devolve se gerou. */
async function gerarSenhaProvisoria(rota, nome, mostrarErro) {
  const confirmou = await confirmarNaTela(
    `Gerar uma nova senha provisória para ${nome}? A senha atual deixa de valer. ` +
      'Só entregue depois de confirmar quem é a pessoa, fora do sistema.',
    'Gerar senha'
  );
  if (!confirmou) return false;
  try {
    const res = await API.post(`${rota}/senha-provisoria`);
    if (!res.ok) {
      mostrarErro(await recusaDeAcesso(res, 'Não foi possível gerar a senha.'));
      return false;
    }
    const { senhaProvisoria } = await res.json();
    mostrarSenhaGerada(nome, senhaProvisoria);
    document.getElementById('senhaGeradaBox').scrollIntoView({ block: 'center' });
    Acessibilidade.focar(document.getElementById('btnCopiarSenha'), { preventScroll: true });
    return true;
  } catch (e) {
    mostrarErro('Erro de conexão. Verifique o servidor.');
    return false;
  }
}

async function gerarSenhaDaLinha(id) {
  const f = funcionariosCarregados.find((x) => x.id === id);
  if (!f) return;
  mensagemDosFuncionarios('');
  if (await gerarSenhaProvisoria(`/funcionarios/${id}`, f.nome, mensagemDosFuncionarios)) {
    // Gerar a senha encerra o pedido "esqueci minha senha" dessa pessoa, se houver.
    carregarPedidosDeSenha();
  }
}

// ── CONTAS SEM FUNCIONÁRIO (só o administrador) ──
// Ex.: o administrador criado na instalação. Não aparece na lista de funcionários.
const CONTAS_POR_PAGINA = 50;
let contasCarregadas = [];

function mensagemDasContas(texto) {
  const msg = document.getElementById('contasMsg');
  msg.textContent = texto;
  definirMensagem(msg, texto ? 'error' : '');
}

function linhaDeAviso(texto) {
  return `<tr><td colspan="4">${escapeHtml(texto)}</td></tr>`;
}

function acoesDaConta(c) {
  // O servidor recusa mexer na própria conta: a linha dela não oferece os botões.
  if (c.propria) return '—';
  if (!c.ativo) {
    return botaoDaLinha('alternarConta', c.id, 'bi-person-check', `Reativar a conta ${c.login}`);
  }
  return (
    botaoDaLinha('gerarSenhaDaConta', c.id, 'bi-key', `Gerar senha provisória para ${c.login}`) +
    botaoDaLinha('alternarConta', c.id, 'bi-person-slash', `Desativar a conta ${c.login}`)
  );
}

function linhaDeConta(c) {
  return `
            <tr>
                <td><strong>${escapeHtml(c.login)}</strong>${c.propria ? ' <small class="texto-suave">(sua conta)</small>' : ''}</td>
                <td>${escapeHtml(c.perfilLabel)}</td>
                <td>${c.ativo ? 'Ativa' : '<span class="badge badge-red">Inativa</span>'}</td>
                <td class="acoes-da-linha">${acoesDaConta(c)}</td>
            </tr>`;
}

async function carregarContas(pagina = 0) {
  const ehAdmin = API.getUser().perfil === 'ADMIN';
  exibir(document.getElementById('painelContas'), ehAdmin);
  if (!ehAdmin) return;
  const corpo = document.querySelector('#tableContas tbody');
  mensagemDasContas('');
  if (!contasCarregadas.length) renderizarHtml(corpo, linhaDeAviso('Carregando...'));
  try {
    const res = await API.get(`/contas?pagina=${pagina}&tamanho=${CONTAS_POR_PAGINA}`);
    if (!res.ok) {
      const falha = await falhaDaResposta(res);
      corpo.replaceChildren(linhaDeEstado(4, falha.tipo, falha.texto));
      mensagemDasContas(falha.texto);
      return;
    }
    contasCarregadas = await res.json();
    const total = parseInt(res.headers.get('X-Total-Count') || '0', 10);
    auditoriaPaginacao(
      '#contasPaginacao',
      {
        pagina,
        total: total > CONTAS_POR_PAGINA ? total : 0,
        totalPaginas: Math.ceil(total / CONTAS_POR_PAGINA),
      },
      carregarContas
    );
    renderizarHtml(corpo, contasCarregadas.length
      ? contasCarregadas.map(linhaDeConta).join('')
      : '');
    if (!contasCarregadas.length) {
      corpo.replaceChildren(linhaDeEstado(4, 'vazio', 'Nenhuma conta sem funcionário.'));
    }
  } catch (e) {
    corpo.replaceChildren(linhaDeEstado(4, 'erro', 'Erro de conexão. Verifique o servidor.'));
    mensagemDasContas('Erro de conexão. Verifique o servidor.');
  }
}

async function alternarConta(id) {
  const c = contasCarregadas.find((x) => x.id === id);
  if (!c) return;
  const pergunta = c.ativo
    ? `Desativar a conta ${c.login}? Ela deixa de entrar no sistema e a sessão aberta é encerrada.`
    : `Reativar a conta ${c.login}? Ela volta a entrar com a senha que já tinha.`;
  if (!(await confirmarNaTela(pergunta, c.ativo ? 'Desativar' : 'Reativar'))) return;
  mensagemDasContas('');
  try {
    const res = await API.patch(`/contas/${id}/${c.ativo ? 'desativar' : 'ativar'}`);
    if (!res.ok) {
      mensagemDasContas(await recusaDeAcesso(res, 'Não foi possível alterar o acesso.'));
      return;
    }
    await carregarContas();
  } catch (e) {
    mensagemDasContas('Erro de conexão. Verifique o servidor.');
  }
}

async function gerarSenhaDaConta(id) {
  const c = contasCarregadas.find((x) => x.id === id);
  if (!c) return;
  mensagemDasContas('');
  if (await gerarSenhaProvisoria(`/contas/${id}`, c.login, mensagemDasContas)) {
    carregarPedidosDeSenha();
  }
}
