// Botão "Mostrar" nos campos de senha marcados com data-revelavel (#239). O campo começa oculto e
// volta a ficar oculto ao enviar ou limpar o formulário; a escolha não é guardada em lugar nenhum.
(function () {
  function prepararCampoDeSenha(campo) {
    // Visível, o campo é texto comum: sem corretor, que em alguns navegadores envia o que foi digitado
    // para fora, e sem maiúscula automática do teclado do celular.
    campo.spellcheck = false;
    campo.setAttribute('autocapitalize', 'off');
    campo.setAttribute('autocorrect', 'off');

    const caixa = document.createElement('div');
    caixa.className = 'senha-campo';
    campo.replaceWith(caixa);

    const botao = document.createElement('button');
    botao.type = 'button';
    botao.className = 'senha-botao';
    botao.setAttribute('aria-controls', campo.id);
    caixa.append(campo, botao);

    function mostrar(visivel) {
      campo.type = visivel ? 'text' : 'password';
      botao.textContent = visivel ? 'Ocultar' : 'Mostrar';
      botao.setAttribute('aria-label', visivel ? 'Ocultar senha' : 'Mostrar senha');
    }

    mostrar(false);
    botao.addEventListener('click', () => mostrar(campo.type === 'password'));
    campo.form.addEventListener('submit', () => mostrar(false));
    campo.form.addEventListener('reset', () => mostrar(false));
  }

  document.querySelectorAll('input[data-revelavel]').forEach(prepararCampoDeSenha);
})();
