// ============================================================
// Troca da senha provisória (obrigatória no primeiro acesso)
// ============================================================

(function () {
  if (!API.getToken()) {
    window.location.href = '/index.html';
    return;
  }

  const form = document.getElementById('trocaForm');
  const msg = document.getElementById('trocaMsg');
  const btn = document.getElementById('trocaBtn');

  function mostrarErro(texto) {
    msg.textContent = texto;
    msg.style.display = 'block';
    msg.focus();
  }

  // O aviso ao vivo também descreve o campo. Se a descrição mudar durante a digitação, o leitor
  // de tela pode ler o texto duas vezes. Por isso ela fica solta enquanto se digita e volta ao
  // sair do campo, para ser lida quando a pessoa retornar.
  function ligarDescricao(campo, aviso, ligar) {
    const ids = (campo.getAttribute('aria-describedby') || '').split(/\s+/).filter(Boolean);
    if (ids.includes(aviso.id) === ligar) return;
    const novos = ligar ? [...ids, aviso.id] : ids.filter((id) => id !== aviso.id);
    if (novos.length) campo.setAttribute('aria-describedby', novos.join(' '));
    else campo.removeAttribute('aria-describedby');
  }

  // Só troca quando muda, para o leitor de tela não repetir a cada tecla.
  function atualizarAviso(campo, aviso, texto) {
    if (aviso.textContent === texto) return;
    if (document.activeElement === campo) ligarDescricao(campo, aviso, false);
    aviso.textContent = texto;
  }

  [['novaSenha', 'forcaSenha'], ['confirmacao', 'conferencia']].forEach(([idCampo, idAviso]) => {
    const campo = document.getElementById(idCampo);
    campo.addEventListener('blur', () => ligarDescricao(campo, document.getElementById(idAviso), true));
  });

  // Indicador só pelo comprimento: a política não pede maiúscula, número nem símbolo.
  function atualizarForca() {
    const senha = document.getElementById('novaSenha').value;
    const aviso = document.getElementById('forcaSenha');
    const user = API.getUser() || {};
    let texto = '';
    if (senha) {
      const normalizada = senha.trim().toLowerCase();
      const login = String(user.login || '').trim().toLowerCase();
      const matricula = String(user.matricula || '').trim().toLowerCase();
      const tamanho = senha.trim().length;
      if (tamanho < 10) {
        texto = 'Força: curta demais. Use ao menos 10 caracteres.';
      } else if (normalizada === login || (matricula && normalizada === matricula)) {
        texto = 'Força: insuficiente. Não use o login nem a matrícula.';
      } else if (tamanho < 14) {
        texto = 'Força: aceitável. Uma frase mais longa deixa a senha mais forte.';
      } else {
        texto = 'Força: boa. O comprimento ajuda mais que símbolos.';
      }
    }
    atualizarAviso(document.getElementById('novaSenha'), aviso, texto);
  }

  const tela = { msg, botao: btn, rotulo: btn.textContent };
  Bloqueio.retomar('troca', tela);

  document.getElementById('sair').addEventListener('click', async (e) => {
    e.preventDefault();
    Bloqueio.liberar('troca');
    await API.sair();
    window.location.href = '/index.html';
  });

  // Aviso enquanto a pessoa digita a confirmação; o envio e o servidor continuam validando.
  function avisarConferencia() {
    const confirmacao = document.getElementById('confirmacao').value;
    const novaSenha = document.getElementById('novaSenha').value;
    let texto = '';
    if (confirmacao) {
      texto = confirmacao === novaSenha ? 'As senhas conferem.' : 'As senhas ainda não conferem.';
    }
    atualizarAviso(document.getElementById('confirmacao'), document.getElementById('conferencia'), texto);
  }

  form.addEventListener('input', () => {
    avisarConferencia();
    atualizarForca();
  });

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (Bloqueio.ativo('troca') || Acessibilidade.travado(btn)) return;
    msg.style.display = 'none';
    const senhaAtual = document.getElementById('senhaAtual').value;
    const novaSenha = document.getElementById('novaSenha').value;
    const confirmacao = document.getElementById('confirmacao').value;

    if (novaSenha !== confirmacao) {
      mostrarErro('As senhas novas não conferem.');
      Acessibilidade.marcarErro(document.getElementById('confirmacao'), msg);
      return;
    }

    Acessibilidade.travar(btn, true);
    btn.textContent = 'Salvando...';
    try {
      const res = await API.post('/auth/trocar-senha', { senhaAtual, novaSenha });
      if (res.ok) {
        // A troca derruba os tokens anteriores: guarda o novo e segue para o painel.
        API.saveSession(await res.json());
        window.location.href = '/dashboard.html';
        return;
      }
      if (res.status === 429) {
        Bloqueio.iniciar('troca', res, tela);
        return;
      }
      mostrarErro((await res.text()) || 'Não foi possível trocar a senha.');
    } catch (err) {
      if (err.message !== 'Sessão expirada.') {
        mostrarErro('Erro de conexão. Verifique o servidor.');
      }
    } finally {
      // O bloqueio por tentativas continua com `disabled`; a trava do envio sai em qualquer caso.
      Acessibilidade.travar(btn, false);
      if (!Bloqueio.ativo('troca')) {
        btn.textContent = tela.rotulo;
      }
    }
  });
})();
