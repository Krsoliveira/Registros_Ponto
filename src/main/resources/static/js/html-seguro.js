// Toda inserção de HTML passa pelo sanitizador. Texto simples deve usar textContent.
function fragmentoHtmlSeguro(elemento, html) {
  if (typeof DOMPurify === 'undefined' || !DOMPurify.isSupported) {
    throw new Error('Sanitização de HTML indisponível.');
  }
  const contextos = {
    TABLE: ['<table>', '</table>', 'table'],
    TBODY: ['<table><tbody>', '</tbody></table>', 'tbody'],
    THEAD: ['<table><thead>', '</thead></table>', 'thead'],
    TFOOT: ['<table><tfoot>', '</tfoot></table>', 'tfoot'],
    TR: ['<table><tbody><tr>', '</tr></tbody></table>', 'tr'],
    SELECT: ['<select multiple>', '</select>', 'select'],
    OPTGROUP: ['<select><optgroup>', '</optgroup></select>', 'optgroup'],
  };
  const contexto = contextos[elemento.tagName];
  const conteudo = String(html ?? '');
  const fragmento = DOMPurify.sanitize(
    contexto ? contexto[0] + conteudo + contexto[1] : conteudo,
    { RETURN_DOM_FRAGMENT: true, USE_PROFILES: { html: true }, FORBID_ATTR: ['style'] }
  );
  // Ícones são decorativos: sem isto o glifo da fonte entra no nome lido pelo leitor de tela.
  fragmento.querySelectorAll('i.bi').forEach((icone) => icone.setAttribute('aria-hidden', 'true'));
  if (!contexto) return fragmento;
  const raiz = fragmento.querySelector(contexto[2]);
  if (!raiz) throw new Error('Contexto HTML inválido.');
  const resultado = document.createDocumentFragment();
  resultado.append(...raiz.childNodes);
  return resultado;
}

function renderizarHtml(elemento, html) {
  elemento.replaceChildren(fragmentoHtmlSeguro(elemento, html));
}

function adicionarHtml(elemento, html) {
  elemento.append(fragmentoHtmlSeguro(elemento, html));
}
