// Dados fictícios para os testes das regras.
async function exemplos(resposta, elemento) {
  const dados = await resposta.json();
  // ruleid: frontend-dados-em-html
  elemento.innerHTML = dados.nome;
  // ok: frontend-dados-em-html
  elemento.textContent = dados.nome;
  // ok: frontend-dados-em-html
  elemento.innerHTML = escapeHtml(dados.nome);
  const texto = localStorage.getItem('texto');
  // ruleid: frontend-dados-em-html
  elemento.insertAdjacentHTML('beforeend', texto);
}
