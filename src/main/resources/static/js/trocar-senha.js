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
  }

  document.getElementById('sair').addEventListener('click', async (e) => {
    e.preventDefault();
    await API.sair();
    window.location.href = '/index.html';
  });

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    msg.style.display = 'none';
    const senhaAtual = document.getElementById('senhaAtual').value;
    const novaSenha = document.getElementById('novaSenha').value;
    const confirmacao = document.getElementById('confirmacao').value;

    if (novaSenha !== confirmacao) {
      mostrarErro('As senhas novas não conferem.');
      return;
    }

    btn.disabled = true;
    btn.textContent = 'Salvando...';
    try {
      const res = await API.post('/auth/trocar-senha', { senhaAtual, novaSenha });
      if (res.ok) {
        // A troca derruba os tokens anteriores: guarda o novo e segue para o painel.
        API.saveSession(await res.json());
        window.location.href = '/dashboard.html';
        return;
      }
      mostrarErro((await res.text()) || 'Não foi possível trocar a senha.');
    } catch (err) {
      if (err.message !== 'Sessão expirada.') {
        mostrarErro('Erro de conexão. Verifique o servidor.');
      }
    } finally {
      btn.disabled = false;
      btn.textContent = 'Salvar nova senha';
    }
  });
})();
