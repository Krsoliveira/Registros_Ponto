// Espelho do mês em PDF. A regra de quem pode baixar o de quem é do servidor; a tela só esconde o
// campo de matrícula de quem não tem o cadastro de funcionários (classe crud-funcionarios).

// Cinco anos: o mais antigo que a tela oferece.
const MESES_OFERECIDOS_NO_ESPELHO = 60;

// O mês corrente é o do fuso do registro de ponto, não o do aparelho.
function mesesDoEspelho() {
  const [ano, mes] = new Intl.DateTimeFormat('en-CA', {
    timeZone: 'America/Sao_Paulo',
    year: 'numeric',
    month: '2-digit',
  })
    .format(new Date())
    .split('-')
    .map(Number);

  return Array.from({ length: MESES_OFERECIDOS_NO_ESPELHO }, (_, atras) => {
    const data = new Date(Date.UTC(ano, mes - 1 - atras, 1));
    return {
      valor: data.toISOString().slice(0, 7),
      nome: data.toLocaleDateString('pt-BR', {
        month: 'long',
        year: 'numeric',
        timeZone: 'UTC',
      }),
    };
  });
}

function mostrarMensagemDoEspelho(texto, estado) {
  const msg = document.getElementById('espelhoMsg');
  msg.textContent = texto;
  definirMensagem(msg, estado);
  exibir(msg, Boolean(texto));
  Acessibilidade.anunciar(texto);
}

// O nome do arquivo vem do servidor (Content-Disposition).
function salvarArquivo(conteudo, cabecalho) {
  const nome = /filename="([^"]+)"/.exec(cabecalho || '');
  const url = URL.createObjectURL(conteudo);
  const link = document.createElement('a');
  link.href = url;
  link.download = nome ? nome[1] : 'espelho.pdf';
  document.body.appendChild(link);
  link.click();
  link.remove();
  // Revogar no mesmo instante cancela o download em alguns navegadores.
  setTimeout(() => URL.revokeObjectURL(url), 60000);
}

async function baixarEspelho(evento) {
  evento.preventDefault();
  const botao = document.getElementById('espelho-baixar');
  if (Acessibilidade.travado(botao)) return;
  const matricula = document.getElementById('espelho-matricula').value.trim();
  const filtro = new URLSearchParams({
    mes: document.getElementById('espelho-mes').value,
  });
  if (matricula) filtro.set('matricula', matricula);

  Acessibilidade.travar(botao, true);
  mostrarMensagemDoEspelho('Gerando o PDF...', '');
  try {
    const res = await API.get(`/espelho?${filtro}`);
    if (!res.ok) {
      mostrarMensagemDoEspelho(
        (await res.text()) || 'Não foi possível gerar o espelho.',
        'error'
      );
      return;
    }
    salvarArquivo(await res.blob(), res.headers.get('Content-Disposition'));
    mostrarMensagemDoEspelho('Espelho baixado.', 'success');
  } catch (e) {
    mostrarMensagemDoEspelho('Erro de conexão. Tente novamente.', 'error');
  } finally {
    Acessibilidade.travar(botao, false);
  }
}

document
  .getElementById('espelho-mes')
  .append(...mesesDoEspelho().map((m) => new Option(m.nome, m.valor)));
document
  .getElementById('formEspelho')
  .addEventListener('submit', baixarEspelho);

const mesDoAuditor = document.getElementById('aud-espelho-mes');
if (mesDoAuditor) {
  mesDoAuditor.append(...mesesDoEspelho().map((m) => new Option(m.nome, m.valor)));
  document
    .getElementById('formEspelhoAuditoria')
    .addEventListener('submit', baixarEspelhoDoAuditor);
}

async function baixarEspelhoDoAuditor(evento) {
  evento.preventDefault();
  const aviso = document.getElementById('audEspelhoMsg');
  const botao = document.getElementById('btnEspelhoAuditoria');
  if (Acessibilidade.travado(botao)) return;
  if (!auditoriaAlvo) {
    aviso.textContent = 'Escolha um funcionário.';
    definirMensagem(aviso, 'error');
    exibir(aviso, true);
    return;
  }
  const filtro = new URLSearchParams({
    mes: mesDoAuditor.value,
    matricula: auditoriaAlvo.matricula,
  });
  Acessibilidade.travar(botao, true);
  aviso.textContent = 'Gerando o PDF...';
  definirMensagem(aviso, '');
  exibir(aviso, true);
  try {
    const res = await API.get(`/espelho?${filtro}`);
    if (!res.ok) {
      aviso.textContent = (await res.text()) || 'Não foi possível gerar o espelho.';
      definirMensagem(aviso, 'error');
      return;
    }
    salvarArquivo(await res.blob(), res.headers.get('Content-Disposition'));
    aviso.textContent = 'Espelho baixado.';
    definirMensagem(aviso, 'success');
  } catch (e) {
    aviso.textContent = 'Erro de conexão. Tente novamente.';
    definirMensagem(aviso, 'error');
  } finally {
    Acessibilidade.travar(botao, false);
  }
}
