// ============================================================
// Contagem regressiva do bloqueio por excesso de tentativas (HTTP 429 + Retry-After).
// Quem bloqueia é o servidor; a tela só mostra quanto falta. A mensagem diz o prazo uma vez
// (leitor de tela anuncia uma vez) e a contagem segue no botão. Guarda apenas o instante do fim,
// nunca o login.
// ============================================================

const Bloqueio = (() => {
  const PREFIXO = 'rp-bloqueio-';
  const TEXTOS = {
    login: 'O login ficou pausado após várias tentativas incorretas, mesmo com a senha certa.',
    troca: 'A troca de senha ficou pausada após várias tentativas incorretas.',
    esqueci: 'Muitos pedidos saíram deste aparelho em pouco tempo.',
  };
  // O proxy também limita as rotas de autenticação e responde 429 sem Retry-After, com HTML no corpo.
  const SEM_PRAZO = 'Muitas tentativas em pouco tempo. Aguarde um instante e tente de novo.';
  const ativos = {};

  function duracao(total) {
    const minutos = Math.floor(total / 60);
    const segundos = total % 60;
    if (!minutos) return `${segundos} s`;
    return segundos ? `${minutos} min ${segundos} s` : `${minutos} min`;
  }

  function restante(escopo) {
    const fim = Number(sessionStorage.getItem(PREFIXO + escopo));
    return fim ? Math.max(0, Math.ceil((fim - Date.now()) / 1000)) : 0;
  }

  function mostrar(elemento, texto) {
    elemento.textContent = texto;
    elemento.style.display = 'block';
    // As telas marcam o aviso com tabindex para o foco chegar até o erro (#106). Um alerta que
    // sai do esconderijo sem receber o foco pode passar calado no leitor de tela.
    if (elemento.hasAttribute('tabindex')) elemento.focus();
  }

  // Encerra a contagem e devolve o botão; a mensagem quem decide é quem chamou.
  function liberar(escopo) {
    sessionStorage.removeItem(PREFIXO + escopo);
    const ativo = ativos[escopo];
    if (!ativo) return false;
    clearInterval(ativo.relogio);
    ativo.botao.disabled = false;
    ativo.botao.textContent = ativo.rotulo;
    delete ativos[escopo];
    return true;
  }

  function contar(escopo, { msg, botao, rotulo }) {
    if (ativos[escopo]) clearInterval(ativos[escopo].relogio);
    const passo = () => {
      const falta = restante(escopo);
      if (!falta) {
        liberar(escopo);
        mostrar(msg, 'Você já pode tentar novamente.');
        return;
      }
      botao.disabled = true;
      botao.textContent = `Aguarde ${duracao(falta)}`;
    };
    ativos[escopo] = { botao, rotulo, relogio: setInterval(passo, 1000) };
    const prazo = duracao(restante(escopo));
    mostrar(msg, `${TEXTOS[escopo]} Aguarde ${prazo} e tente de novo.`);
    passo();
  }

  return {
    ativo: (escopo) => restante(escopo) > 0,
    liberar,
    // Chamada com a resposta 429 recebida.
    iniciar(escopo, resposta, tela) {
      const segundos = parseInt(resposta.headers.get('Retry-After'), 10);
      if (!(segundos > 0)) {
        mostrar(tela.msg, SEM_PRAZO);
        return;
      }
      sessionStorage.setItem(PREFIXO + escopo, String(Date.now() + segundos * 1000));
      contar(escopo, tela);
    },
    // Recarregar a página não zera a contagem.
    retomar(escopo, tela) {
      if (restante(escopo) > 0) contar(escopo, tela);
    },
  };
})();
