// ============================================================
// API Helper — gerencia token JWT automaticamente
// ============================================================

const API = {
  base: '/api',

  getToken() {
    return localStorage.getItem('token');
  },
  getUser() {
    return JSON.parse(localStorage.getItem('user') || 'null');
  },

  saveSession(data) {
    localStorage.setItem('token', data.token);
    localStorage.setItem(
      'user',
      JSON.stringify({
        login: data.login,
        perfil: data.perfil,
        nomeFuncionario: data.nomeFuncionario || data.login,
        matricula: data.matricula || null,
        funcionarioId: data.funcionarioId || null,
      })
    );
  },

  clearSession() {
    localStorage.removeItem('token');
    localStorage.removeItem('user');
  },

  async request(method, path, body = null) {
    const headers = { 'Content-Type': 'application/json' };
    const token = this.getToken();
    if (token) headers['Authorization'] = `Bearer ${token}`;

    const options = { method, headers };
    if (body) options.body = JSON.stringify(body);

    const response = await fetch(this.base + path, options);

    if (response.status === 401) {
      // O servidor diz o motivo: outro login derrubou esta sessão ou ela expirou. A tela de login
      // explica, em vez de só pedir a senha de novo.
      const corpo = await response
        .clone()
        .json()
        .catch(() => null);
      const motivo =
        corpo && corpo.codigo === 'SESSAO_SUBSTITUIDA' ? 'outro-aparelho' : 'sessao-expirada';
      this.clearSession();
      window.location.href = `/index.html?motivo=${motivo}`;
      throw new Error('Sessão expirada.');
    }
    if (response.status === 403) {
      // Senha provisória: a API só aceita a troca. Leva o usuário à tela de troca (a trava é do servidor).
      const corpo = await response
        .clone()
        .json()
        .catch(() => null);
      if (corpo && corpo.codigo === 'SENHA_PROVISORIA') {
        window.location.href = '/trocar-senha.html';
        throw new Error('Senha provisória.');
      }
    }
    return response;
  },

  // Sair encerra a sessão no servidor (o token deixa de valer em qualquer lugar) e depois no
  // navegador. Se o servidor não responder, sai do mesmo jeito: o navegador nunca fica preso.
  async sair() {
    const token = this.getToken();
    if (token) {
      await fetch(this.base + '/auth/sair', {
        method: 'POST',
        headers: { Authorization: `Bearer ${token}` },
      }).catch(() => null);
    }
    this.clearSession();
  },

  get(path) {
    return this.request('GET', path);
  },
  post(path, body) {
    return this.request('POST', path, body);
  },
  put(path, body) {
    return this.request('PUT', path, body);
  },
  patch(path, body) {
    return this.request('PATCH', path, body);
  },
  excluir(path) {
    return this.request('DELETE', path);
  },
};

// Abas do mesmo navegador dividem a sessão (localStorage). Se outra aba entrou com outro usuário ou
// saiu, esta aba não pode seguir mostrando a tela de quem estava antes: recarrega com a sessão atual
// ou volta ao login. O evento "storage" só dispara nas OUTRAS abas, nunca na que fez a mudança.
window.addEventListener('storage', (evento) => {
  if (evento.key !== 'token' && evento.key !== 'user' && evento.key !== null) return;
  if (!localStorage.getItem('token')) {
    window.location.href = '/index.html';
    return;
  }
  window.location.reload();
});
