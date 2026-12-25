// Tabela larga no celular vira uma lista de cartões (ver .tabela-empilhada em css/style.css): em vez de
// rolar por dentro do painel e esconder o Local e os botões de ação, cada linha mostra todos os dados,
// com o nome da coluna ao lado. Aqui cada célula ganha data-label com o texto do cabeçalho; o CSS é
// quem empilha, só em tela estreita. Nada de HTML novo: as tabelas continuam as mesmas no desktop.
(function () {
  const MINIMO_DE_COLUNAS = 3;

  function rotular(tabela) {
    const cabecalhos = Array.from(tabela.querySelectorAll('thead th')).map((th) =>
      th.textContent.trim()
    );
    if (cabecalhos.length < MINIMO_DE_COLUNAS) return;
    tabela.classList.add('tabela-empilhada');
    tabela.querySelectorAll('tbody tr').forEach((linha) => {
      let coluna = 0;
      Array.from(linha.children).forEach((celula) => {
        // Linha de aviso (colspan: "Nenhuma marcação...") não tem coluna própria: fica sem rótulo.
        if (celula.colSpan === 1 && cabecalhos[coluna]) {
          if (celula.getAttribute('data-label') !== cabecalhos[coluna]) {
            celula.setAttribute('data-label', cabecalhos[coluna]);
          }
        }
        coluna += celula.colSpan;
      });
    });
  }

  function rotularTudo() {
    document.querySelectorAll('table.data-table').forEach(rotular);
  }

  // As linhas são montadas pelo dashboard.js depois que os dados chegam: rotula de novo a cada
  // mudança, uma vez por quadro. Só observa a inclusão de nós (setAttribute não dispara de novo).
  let agendado = false;
  new MutationObserver(() => {
    if (agendado) return;
    agendado = true;
    requestAnimationFrame(() => {
      agendado = false;
      rotularTudo();
    });
  }).observe(document.body, { childList: true, subtree: true });

  rotularTudo();
})();
