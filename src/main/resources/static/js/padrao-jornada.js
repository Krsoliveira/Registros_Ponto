// Campo "Jornada" do cadastro e da edição de funcionário (#149): segunda a sexta (carga ÷ 5), por dia
// da semana ou em ciclo. Quem valida é o servidor; aqui só se monta o padrão que a API recebe.

const DIAS_DA_SEMANA = ['Seg', 'Ter', 'Qua', 'Qui', 'Sex', 'Sáb', 'Dom'];
const CICLO_MINIMO = 2;
const CICLO_MAXIMO = 28;
const ATALHOS_DE_CICLO = {
  '12x36': { minutos: [660, 0], feriadoAbate: false },
  '6x1': { minutos: [440, 440, 440, 440, 440, 440, 0], feriadoAbate: true },
};

/** 440 -> "7:20", 480 -> "8". */
function minutosParaTexto(minutos) {
  const resto = minutos % 60;
  const horas = Math.floor(minutos / 60);
  return resto ? `${horas}:${String(resto).padStart(2, '0')}` : String(horas);
}

/** "7:20" -> 440; vazio é folga. O formato é barrado antes pelo pattern do campo. */
function textoParaMinutos(texto) {
  const [horas, minutos] = texto.trim().split(':');
  return (parseInt(horas, 10) || 0) * 60 + (parseInt(minutos, 10) || 0);
}

/** Média semanal do ciclo, em horas com duas casas, como o servidor calcula. */
function cargaMediaDoCiclo(minutos) {
  const soma = minutos.reduce((total, m) => total + m, 0);
  return Math.round(((soma * 7) / minutos.length / 60) * 100) / 100;
}

/** A segunda-feira da semana de uma data "aaaa-mm-dd": o primeiro dia do padrão semanal. */
function segundaDaSemana(dataIso) {
  const data = new Date(`${dataIso}T12:00:00Z`);
  data.setUTCDate(data.getUTCDate() - ((data.getUTCDay() + 6) % 7));
  return data.toISOString().slice(0, 10);
}

function ehPadraoSemanal(padrao) {
  return (
    !!padrao &&
    padrao.minutosPorDia.length === DIAS_DA_SEMANA.length &&
    segundaDaSemana(padrao.referencia) === padrao.referencia
  );
}

function mesmoPadrao(a, b) {
  return (
    !!a &&
    !!b &&
    a.referencia === b.referencia &&
    a.feriadoAbate === b.feriadoAbate &&
    a.minutosPorDia.join() === b.minutosPorDia.join()
  );
}

function criarElemento(tag, propriedades = {}, filhos = []) {
  const elemento = Object.assign(document.createElement(tag), propriedades);
  elemento.append(...filhos);
  return elemento;
}

function criarGrupo(rotulo, controle) {
  return criarElemento('div', { className: 'field-group' }, [
    criarElemento('label', { htmlFor: controle.id, textContent: rotulo }),
    controle,
  ]);
}

/**
 * Monta o campo dentro de `container`. `campoCarga` é a carga semanal do mesmo formulário: com padrão
 * ela é a média do ciclo, calculada e bloqueada.
 */
function criarCampoDePadrao(container, campoCarga) {
  const id = (nome) => `${container.id}-${nome}`;
  let cargaDigitada = null;

  const modo = criarElemento('select', { id: id('modo'), className: 'styled-select' }, [
    criarElemento('option', { value: 'semana', textContent: 'Segunda a sexta (carga ÷ 5)' }),
    criarElemento('option', { value: 'dias', textContent: 'Por dia da semana' }),
    criarElemento('option', { value: 'ciclo', textContent: 'Em ciclo (12x36, 6x1…)' }),
  ]);
  const tamanho = criarElemento('input', {
    id: id('tamanho'),
    type: 'number',
    min: CICLO_MINIMO,
    max: CICLO_MAXIMO,
    step: 1,
  });
  const referencia = criarElemento('input', { id: id('referencia'), type: 'date' });
  const atalhos = Object.keys(ATALHOS_DE_CICLO).map((nome) => {
    const botao = criarElemento('button', { type: 'button', className: 'btn-sm', textContent: nome });
    botao.addEventListener('click', () => aplicarAtalho(ATALHOS_DE_CICLO[nome]));
    return botao;
  });
  const blocoDoCiclo = criarElemento('div', {}, [
    criarElemento('div', { className: 'padrao-atalhos' }, atalhos),
    criarElemento('div', { className: 'field-row' }, [
      criarGrupo('Dias no ciclo', tamanho),
      criarGrupo('Data do dia 1', referencia),
    ]),
  ]);
  const dias = criarElemento('div', { className: 'padrao-dias' });
  const feriado = criarElemento('input', { type: 'checkbox', checked: true });
  const resumo = criarElemento('small', { className: 'field-help' });
  resumo.setAttribute('aria-live', 'polite');
  const blocoDoPadrao = criarElemento('fieldset', { className: 'padrao-bloco' }, [
    criarElemento('legend', { textContent: 'Horas esperadas em cada dia (8 ou 7:20; vazio é folga)' }),
    blocoDoCiclo,
    dias,
    criarElemento('label', { className: 'padrao-feriado' }, [feriado, ' Feriado abate o esperado']),
    resumo,
  ]);
  container.append(criarGrupo('Jornada', modo), blocoDoPadrao);

  const campos = () => [...dias.querySelectorAll('input')];
  const minutos = () => campos().map((campo) => textoParaMinutos(campo.value));

  function desenharDias(rotulos, valores) {
    dias.replaceChildren(
      ...rotulos.map((rotulo, i) => {
        const campo = criarElemento('input', {
          id: id(`dia-${i}`),
          type: 'text',
          autocomplete: 'off',
          pattern: '([01]?\\d|2[0-4])(:[0-5]\\d)?',
          title: 'Horas do dia: 8 ou 7:20',
          value: valores[i] ? minutosParaTexto(valores[i]) : '',
        });
        campo.addEventListener('input', atualizarCarga);
        return criarGrupo(rotulo, campo);
      })
    );
    atualizarCarga();
  }

  function desenharCiclo(valores) {
    tamanho.value = valores.length;
    desenharDias(
      valores.map((_, i) => `Dia ${i + 1}`),
      valores
    );
  }

  function atualizarCarga() {
    if (modo.value === 'semana' || !campos().length) return;
    const media = cargaMediaDoCiclo(minutos());
    campoCarga.value = String(media).replace('.', ',');
    resumo.textContent = `Carga semanal: ${campoCarga.value} h${modo.value === 'ciclo' ? ' (média do ciclo)' : ''}.`;
  }

  function mostrarModo() {
    const comPadrao = modo.value !== 'semana';
    if (comPadrao && !campoCarga.disabled) cargaDigitada = campoCarga.value;
    if (!comPadrao && campoCarga.disabled) campoCarga.value = cargaDigitada;
    campoCarga.disabled = comPadrao;
    exibir(blocoDoPadrao, comPadrao);
    exibir(blocoDoCiclo, modo.value === 'ciclo');
    // Campo escondido continua sendo validado pelo navegador: fora do modo, ele sai do formulário.
    blocoDoPadrao.disabled = !comPadrao;
    tamanho.disabled = referencia.disabled = modo.value !== 'ciclo';
    referencia.required = modo.value === 'ciclo';
  }

  function aplicarAtalho(atalho) {
    feriado.checked = atalho.feriadoAbate;
    desenharCiclo(atalho.minutos);
  }

  modo.addEventListener('change', () => {
    // Vindo de outro padrão, o campo mostra a média dele: os dias partem da carga de antes.
    const base = campoCarga.disabled ? cargaDigitada : campoCarga.value;
    const cargaAtual = parseFloat(String(base).replace(',', '.')) || 0;
    mostrarModo();
    // Um atalho pode ter desligado o "feriado abate": o desligado não passa para outro modo sem ser visto.
    feriado.checked = true;
    if (modo.value === 'dias') {
      const porDia = Math.round((cargaAtual * 60) / 5);
      desenharDias(DIAS_DA_SEMANA, [porDia, porDia, porDia, porDia, porDia, 0, 0]);
    } else if (modo.value === 'ciclo') {
      desenharCiclo(Array(CICLO_MINIMO).fill(0));
    }
  });
  tamanho.addEventListener('change', () => {
    const novo = parseInt(tamanho.value, 10);
    if (!(novo >= CICLO_MINIMO && novo <= CICLO_MAXIMO)) return;
    const atuais = minutos();
    desenharCiclo(Array.from({ length: novo }, (_, i) => atuais[i] || 0));
  });

  /** Mostra o padrão gravado; sem argumento, volta a segunda a sexta. */
  function carregar(padrao) {
    modo.value = !padrao ? 'semana' : ehPadraoSemanal(padrao) ? 'dias' : 'ciclo';
    // Sai do padrão do funcionário anterior sem levar a carga dele para este formulário.
    campoCarga.disabled = false;
    mostrarModo();
    feriado.checked = padrao ? padrao.feriadoAbate : true;
    referencia.value = padrao ? padrao.referencia : hojeIso();
    if (modo.value === 'dias') desenharDias(DIAS_DA_SEMANA, padrao.minutosPorDia);
    if (modo.value === 'ciclo') desenharCiclo(padrao.minutosPorDia);
  }

  /**
   * O padrão montado, ou null em segunda a sexta. No modo por dia da semana a referência é uma
   * segunda-feira; a do padrão que já vale é mantida, para "nada mudou" continuar sendo nada.
   */
  function ler(emVigor, dataDeInicio) {
    if (modo.value === 'semana') return null;
    let inicio = referencia.value;
    if (modo.value === 'dias') {
      inicio = ehPadraoSemanal(emVigor) ? emVigor.referencia : segundaDaSemana(dataDeInicio);
    }
    return { minutosPorDia: minutos(), referencia: inicio, feriadoAbate: feriado.checked };
  }

  carregar(null);
  return { carregar, ler, aoMudar: (acao) => container.addEventListener('change', acao) };
}
