// ============================================================
// Página de Login
// ============================================================

// Se já está autenticado, redireciona direto
(function () {
    if (localStorage.getItem('token') && localStorage.getItem('user')) {
        window.location.href = '/dashboard.html';
    }
})();

// Voltou ao login por causa da sessão: explica o porquê (o servidor mandou o motivo no 401).
(function () {
    const MOTIVOS = {
        'outro-aparelho': 'Sua sessão foi encerrada porque você entrou em outro aparelho.',
        'sessao-expirada': 'Sua sessão expirou. Entre novamente.'
    };
    const motivo = new URLSearchParams(window.location.search).get('motivo');
    const texto = MOTIVOS[motivo];
    if (!texto) return;
    mostrarErroDoLogin(texto);
    window.history.replaceState(null, '', '/index.html');
})();

function mostrarErroDoLogin(texto) {
    const aviso = document.getElementById('loginError');
    aviso.textContent = texto;
    aviso.style.display = 'block';
    aviso.focus();
}

const TELA_DO_LOGIN = {
    msg: document.getElementById('loginError'),
    botao: document.getElementById('loginBtn'),
    rotulo: document.getElementById('loginBtn').textContent
};
Bloqueio.retomar('login', TELA_DO_LOGIN);
if (TELA_DO_LOGIN.msg.style.display === 'block') TELA_DO_LOGIN.msg.focus();

// O bloqueio é por conta: outra pessoa no mesmo computador não pode ficar presa na contagem de
// quem errou. Trocou o login, o botão volta e o servidor decide de novo.
document.getElementById('login').addEventListener('input', () => {
    if (Bloqueio.liberar('login')) TELA_DO_LOGIN.msg.style.display = 'none';
});

document.getElementById('loginForm').addEventListener('submit', async (e) => {
    e.preventDefault();
    if (Bloqueio.ativo('login') || Acessibilidade.travado(TELA_DO_LOGIN.botao)) return;

    const login = document.getElementById('login').value.trim();
    const senha = document.getElementById('senha').value;
    const errorDiv = document.getElementById('loginError');
    const btn = document.getElementById('loginBtn');

    errorDiv.style.display = 'none';
    btn.textContent = 'Entrando...';
    Acessibilidade.travar(btn, true);

    try {
        const response = await fetch('/api/auth/login', {
            method: 'POST',
            headers: { 'Content-Type': 'application/json' },
            body: JSON.stringify({ login, senha })
        });

        if (response.status === 429) {
            Bloqueio.iniciar('login', response, TELA_DO_LOGIN);
        } else if (response.ok) {
            const data = await response.json();
            localStorage.setItem('token', data.token);
            localStorage.setItem('user', JSON.stringify({
                login:           data.login,
                perfil:          data.perfil,
                nomeFuncionario: data.nomeFuncionario || data.login,
                matricula:       data.matricula || null,
                funcionarioId:   data.funcionarioId || null
            }));
            // Senha provisória: a API só aceita a troca, então vai direto para a tela de troca.
            window.location.href = data.precisaTrocarSenha ? '/trocar-senha.html' : '/dashboard.html';
        } else {
            const msg = await response.text();
            mostrarErroDoLogin(msg || 'Login ou senha incorretos.');
            if (response.status === 400 || response.status === 401) {
                Acessibilidade.marcarErro(document.getElementById('login'), errorDiv);
                Acessibilidade.marcarErro(document.getElementById('senha'), errorDiv);
            }
        }
    } catch (err) {
        mostrarErroDoLogin('Erro de conexão. Verifique o servidor.');
    } finally {
        // O bloqueio por tentativas continua com `disabled`; a trava do envio sai em qualquer caso.
        Acessibilidade.travar(btn, false);
        if (!Bloqueio.ativo('login')) {
            btn.textContent = TELA_DO_LOGIN.rotulo;
        }
    }
});