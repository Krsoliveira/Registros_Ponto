// Acessibilidade das telas (#98): foco, anúncios para leitor de tela e erros ligados aos campos.
// Carregado antes dos demais scripts de cada página. Texto sempre por textContent.

const Acessibilidade = (() => {
  const erros = new Map(); // campo -> id da mensagem que o descreve
  const origens = new Map(); // painel aberto -> controle que o abriu
  let sequencia = 0;
  let ultimoFoco = null;
  let anuncioPendente = [];
  let prazoDoAnuncio = null;

  const movimentoReduzido = () => window.matchMedia('(prefers-reduced-motion: reduce)').matches;
  const rolagem = () => (movimentoReduzido() ? 'auto' : 'smooth');

  function disponivel(el) {
    return !!el && el.isConnected && !el.disabled && !el.closest('[inert]') && el.getClientRects().length > 0;
  }

  function focar(el, opcoes) {
    if (!disponivel(el)) return false;
    if (!el.matches('a[href], button, input, select, textarea, [tabindex]')) {
      el.setAttribute('tabindex', '-1');
    }
    el.focus(opcoes);
    return document.activeElement === el;
  }

  const titulo = () => document.getElementById('pageTitle');

  // ── Anúncios ──
  // Região fixa e sempre presente: uma região criada junto com o texto costuma ser ignorada.
  if (!document.getElementById('anuncioTela')) {
    const regiao = document.createElement('div');
    regiao.id = 'anuncioTela';
    regiao.className = 'so-leitor';
    regiao.setAttribute('role', 'status');
    regiao.setAttribute('aria-live', 'polite');
    document.body.appendChild(regiao);
  }

  function anunciar(texto) {
    const regiao = document.getElementById('anuncioTela');
    if (!regiao || !texto) return;
    if (!anuncioPendente.includes(texto)) anuncioPendente.push(texto);
    if (prazoDoAnuncio) return;
    regiao.textContent = '';
    prazoDoAnuncio = setTimeout(() => {
      regiao.textContent = anuncioPendente.join(' ');
      anuncioPendente = [];
      prazoDoAnuncio = null;
    }, 150);
  }

  function anunciarSeVisivel(el, texto) {
    queueMicrotask(() => {
      if (el.isConnected && el.getClientRects().length > 0) anunciar(texto);
    });
  }

  // ── Erros ligados ao campo ──
  function descricoes(campo) {
    return (campo.getAttribute('aria-describedby') || '').split(/\s+/).filter(Boolean);
  }

  function definirDescricoes(campo, ids) {
    if (ids.length) campo.setAttribute('aria-describedby', ids.join(' '));
    else campo.removeAttribute('aria-describedby');
  }

  function limparErro(campo) {
    const id = erros.get(campo);
    if (!id) return;
    erros.delete(campo);
    campo.removeAttribute('aria-invalid');
    definirDescricoes(campo, descricoes(campo).filter((d) => d !== id));
    const propria = document.getElementById(id);
    if (propria && propria.classList.contains('erro-do-campo')) propria.remove();
  }

  function limparErros(raiz = document) {
    [...erros.keys()].forEach((campo) => {
      if (!campo.isConnected || raiz.contains(campo)) limparErro(campo);
    });
  }

  function marcarErro(campo, mensagem) {
    if (!campo || !mensagem || !mensagem.id) return;
    limparErro(campo);
    erros.set(campo, mensagem.id);
    campo.setAttribute('aria-invalid', 'true');
    definirDescricoes(campo, [mensagem.id, ...descricoes(campo).filter((d) => d !== mensagem.id)]);
  }

  function textoDaValidacao(campo) {
    const v = campo.validity;
    if (v.valueMissing) return campo.tagName === 'SELECT' ? 'Selecione uma opção.' : 'Preencha este campo.';
    if (v.patternMismatch) return campo.title ? `Formato inválido. ${campo.title}.` : 'Formato inválido.';
    if (v.tooShort) return `Use ao menos ${campo.minLength} caracteres.`;
    if (v.rangeUnderflow || v.rangeOverflow || v.stepMismatch) {
      if (campo.type === 'number') {
        const faixa = campo.min !== '' && campo.max !== '' ? `Use um valor de ${campo.min} a ${campo.max}` : 'Valor inválido';
        return v.stepMismatch ? `${faixa}, em passos de ${campo.step}.` : `${faixa}.`;
      }
      return 'Escolha uma data dentro do período permitido.';
    }
    return 'Valor inválido.';
  }

  function mostrarErroProprio(campo) {
    limparErro(campo);
    const aviso = document.createElement('small');
    aviso.className = 'erro-do-campo';
    aviso.id = `${campo.id || `campo-${++sequencia}`}-erro`;
    aviso.textContent = textoDaValidacao(campo);
    const linha = campo.closest('.inclusao-linha');
    if (linha) linha.appendChild(aviso);
    else (campo.closest('.senha-campo') || campo).after(aviso);
    marcarErro(campo, aviso);
  }

  // O navegador continua barrando o envio; o erro passa a ficar escrito junto do campo.
  let focarPrimeiro = false;
  document.addEventListener(
    'invalid',
    (evento) => {
      evento.preventDefault();
      mostrarErroProprio(evento.target);
      if (focarPrimeiro) return;
      focarPrimeiro = true;
      // Sem troca de foco (Enter dentro do próprio campo), o leitor de tela não relê a descrição.
      if (document.activeElement === evento.target) anunciar(textoDaValidacao(evento.target));
      focar(evento.target);
      setTimeout(() => {
        focarPrimeiro = false;
      });
    },
    true
  );

  function aoEditar(evento) {
    const campo = evento.target;
    if (!erros.has(campo)) return;
    const propria = document.getElementById(erros.get(campo));
    if (propria && propria.classList.contains('erro-do-campo') && !campo.validity.valid) return;
    limparErro(campo);
  }
  document.addEventListener('input', aoEditar, true);
  document.addEventListener('change', aoEditar, true);
  document.addEventListener('reset', (evento) => limparErros(evento.target), true);
  document.addEventListener('submit', (evento) => limparErros(evento.target), true);

  // ── Envio em andamento ──
  // `disabled` tira o foco do botão e o leitor de tela anuncia a ida e a volta por cima do
  // resultado. Com aria-disabled o foco fica no lugar e o segundo envio continua barrado.
  const travado = (botao) => !!botao && botao.getAttribute('aria-disabled') === 'true';

  function travar(botao, emEnvio) {
    if (emEnvio) botao.setAttribute('aria-disabled', 'true');
    else botao.removeAttribute('aria-disabled');
  }

  function barrar(evento) {
    evento.preventDefault();
    evento.stopImmediatePropagation();
  }
  window.addEventListener('click', (evento) => {
    if (evento.target.closest && travado(evento.target.closest('button'))) barrar(evento);
  }, true);
  window.addEventListener('submit', (evento) => {
    if (evento.target.querySelector('button[aria-disabled="true"]')) barrar(evento);
  }, true);

  // ── Foco em painéis que abrem e fecham ──
  function lembrar(el) {
    if (!el || el === document.body) return null;
    const ancora = el.closest('[id]');
    const { acao, id } = el.dataset || {};
    const rotulo = el.getAttribute('aria-label') || el.textContent.trim();
    return { el, ancora, acao, id, rotulo, linha: el.closest('tr') };
  }

  function reencontrar(origem) {
    if (!origem) return null;
    if (disponivel(origem.el)) return origem.el;
    if (!origem.ancora || !origem.ancora.isConnected) return null;
    const candidatos = [...origem.ancora.querySelectorAll('button, a[href]')].filter(disponivel);
    if (origem.acao) {
      return candidatos.find((c) => c.dataset.acao === origem.acao && c.dataset.id === origem.id) || null;
    }
    if (origem.linha) return null;
    return candidatos.find((c) => (c.getAttribute('aria-label') || c.textContent.trim()) === origem.rotulo) || null;
  }

  function abrirPainel(painel, destino, origem = document.activeElement) {
    origens.set(painel, lembrar(origem));
    focar(destino);
  }

  // Devolve o foco a quem abriu o painel. Se a lista ainda vai ser refeita, o vigia abaixo acompanha.
  function fecharPainel(painel, reserva) {
    const origem = origens.get(painel);
    origens.delete(painel);
    if (!origem) return;
    const alvo = reencontrar(origem);
    if (alvo && focar(alvo)) return;
    if (focar(reserva || origem.ancora || titulo(), { preventScroll: true }) && origem.ancora) {
      ultimoFoco = { ...origem, reserva: document.activeElement };
    }
  }

  // ── Vigia do foco: controle desabilitado, escondido ou refeito não deixa o foco cair no início ──
  document.addEventListener('focusin', (evento) => {
    if (evento.target.closest('dialog')) return;
    ultimoFoco = lembrar(evento.target);
  });
  document.addEventListener('focusout', (evento) => {
    const saiu = evento.target;
    if (evento.relatedTarget) return;
    setTimeout(() => {
      // Saiu por vontade própria (clique no fundo): não há o que recuperar.
      if (ultimoFoco && ultimoFoco.el === saiu && disponivel(saiu) && document.activeElement === document.body) {
        ultimoFoco = null;
      }
    });
  });

  function recuperarFoco() {
    if (!ultimoFoco || document.querySelector('dialog[open]')) return;
    const ativo = document.activeElement;
    if (ultimoFoco.reserva) {
      if (ativo !== ultimoFoco.reserva) return;
      const alvo = reencontrar(ultimoFoco);
      if (alvo) focar(alvo, { preventScroll: true });
      return;
    }
    const perdido = !ativo || ativo === document.body || !disponivel(ativo);
    if (!perdido) return;
    const alvo = reencontrar(ultimoFoco);
    if (alvo) {
      focar(alvo, { preventScroll: true });
      return;
    }
    const { ancora } = ultimoFoco;
    const guardado = ultimoFoco;
    const reserva = disponivel(ancora) && ancora !== guardado.el ? ancora : titulo();
    if (reserva && focar(reserva, { preventScroll: true })) {
      ultimoFoco = { ...guardado, reserva };
    }
  }

  // ── Troca de tela ──
  function telaAberta() {
    document.querySelectorAll('.nav-item').forEach((item) => {
      if (item.classList.contains('active')) item.setAttribute('aria-current', 'page');
      else item.removeAttribute('aria-current');
    });
    const h1 = titulo();
    if (h1) document.title = `${h1.textContent} — Registro de Ponto`;
  }

  function irParaOTitulo() {
    window.scrollTo(0, 0);
    focar(titulo(), { preventScroll: true });
  }

  document.addEventListener('click', (evento) => {
    const atalho = evento.target.closest && evento.target.closest('.pular-para-conteudo');
    if (!atalho) return;
    evento.preventDefault();
    irParaOTitulo();
  });

  if (titulo()) {
    let agendado = false;
    new MutationObserver(() => {
      if (agendado || !ultimoFoco) return;
      agendado = true;
      setTimeout(() => {
        agendado = false;
        recuperarFoco();
      }, 50);
    }).observe(document.body, {
      childList: true,
      subtree: true,
      attributes: true,
      attributeFilter: ['disabled', 'class', 'style', 'hidden'],
    });
    if (typeof Chart !== 'undefined' && movimentoReduzido()) Chart.defaults.animation = false;
  }

  return {
    rolagem,
    focar,
    travar,
    travado,
    anunciar,
    anunciarSeVisivel,
    marcarErro,
    limparErro,
    limparErros,
    lembrar,
    reencontrar,
    abrirPainel,
    fecharPainel,
    telaAberta,
    irParaOTitulo,
  };
})();
