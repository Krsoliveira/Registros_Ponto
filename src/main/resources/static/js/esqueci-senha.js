// ============================================================
// "Esqueci minha senha": só registra o pedido; o RH atende pelo painel
// ============================================================

(function () {
  const form = document.getElementById('esqueciForm');
  const msgErro = document.getElementById('esqueciMsg');
  const msgOk = document.getElementById('esqueciOk');
  const btn = document.getElementById('esqueciBtn');
  const ROTULO = 'Enviar pedido';

  function mostrar(elemento, texto) {
    elemento.textContent = texto;
    elemento.style.display = 'block';
  }

  function mostrarErro(texto) {
    mostrar(msgErro, texto);
    Acessibilidade.focar(msgErro);
  }

  // Focar uma região role="status" faz o leitor de tela dizer só o papel, e uma região que nasce
  // escondida costuma ser ignorada. O foco fica onde está e o texto sai uma vez pela região fixa.
  function mostrarSucesso(texto) {
    mostrar(msgOk, texto);
    Acessibilidade.anunciar(texto);
  }

  const tela = { msg: msgErro, botao: btn, rotulo: ROTULO };
  Bloqueio.retomar('esqueci', tela);

  form.addEventListener('submit', async (e) => {
    e.preventDefault();
    if (Bloqueio.ativo('esqueci') || Acessibilidade.travado(btn)) return;
    msgErro.style.display = 'none';
    msgOk.style.display = 'none';
    Acessibilidade.travar(btn, true);
    btn.textContent = 'Enviando...';
    try {
      const login = document.getElementById('login').value.trim();
      const res = await fetch('/api/auth/esqueci-senha', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ login }),
      });
      if (res.status === 429) {
        Bloqueio.iniciar('esqueci', res, tela);
        return;
      }
      const texto = await res.text();
      if (res.ok) {
        mostrarSucesso(texto);
      } else {
        mostrarErro(texto || 'Não foi possível enviar o pedido.');
        if (res.status === 400) Acessibilidade.marcarErro(document.getElementById('login'), msgErro);
      }
    } catch (err) {
      mostrarErro('Erro de conexão. Verifique o servidor.');
    } finally {
      // O bloqueio por tentativas continua com `disabled`; a trava do envio sai em qualquer caso.
      Acessibilidade.travar(btn, false);
      if (!Bloqueio.ativo('esqueci')) {
        btn.textContent = ROTULO;
      }
    }
  });
})();
