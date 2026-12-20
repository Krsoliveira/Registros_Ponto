// Acesso das pessoas na tela de funcionários (#230): desativar, reativar e gerar senha provisória.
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
  if (!window.confirm(pergunta)) return;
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
async function gerarSenhaProvisoria(funcionarioId, nome, mostrarErro) {
  const confirmou = window.confirm(
    `Gerar uma nova senha provisória para ${nome}? A senha atual deixa de valer. ` +
      'Só entregue depois de confirmar quem é a pessoa, fora do sistema.'
  );
  if (!confirmou) return false;
  try {
    const res = await API.post(`/funcionarios/${funcionarioId}/senha-provisoria`);
    if (!res.ok) {
      mostrarErro(await recusaDeAcesso(res, 'Não foi possível gerar a senha.'));
      return false;
    }
    const { senhaProvisoria } = await res.json();
    mostrarSenhaGerada(nome, senhaProvisoria);
    document.getElementById('senhaGeradaBox').scrollIntoView({ block: 'center' });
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
  if (await gerarSenhaProvisoria(id, f.nome, mensagemDosFuncionarios)) {
    // Gerar a senha encerra o pedido "esqueci minha senha" dessa pessoa, se houver.
    carregarPedidosDeSenha();
  }
}
