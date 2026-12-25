# ADR-0013: Jornada esperada por padrão em ciclo

- **Status**: Aceita
- **Data**: 2026-12-19

## Contexto

O esperado de horas é a carga semanal dividida por 5, de segunda a sexta. Sábado de meio período, 6x1 e 12x36 ficam com o saldo diário errado (#149). No 12x36 os dias trabalhados mudam de uma semana para a outra, então não há um "dia da semana" fixo a configurar.

Premissa do dono do projeto (19/12/2026): não há, por enquanto, turno que passe da meia-noite. Segue valendo o limite de expediente até 23:30 (RN-14 da [spec do REP-P](../specs/2026-11-rep-p-registro-imutavel.md)).

## Decisão

- Cada vigência de jornada pode ter um **padrão em ciclo**: os minutos esperados em cada dia do ciclo (2 a 28 dias), a data que é o primeiro dia do ciclo e se o feriado abate o esperado.
- O esperado de uma data é o valor da posição dela no ciclo. A semana é um ciclo de 7 dias; o 12x36 é um ciclo de 2.
- **Sem padrão, nada muda**: carga ÷ 5, de segunda a sexta, menos os feriados.
- Banco: colunas opcionais em `jornada_funcionario` (V22). Nenhum dado existente é convertido.
- O calendário passa a informar só os feriados. Quem diz se o dia é de trabalho é a jornada.
- A carga semanal de quem tem padrão é a média calculada a partir dele, para o campo atual da API continuar verdadeiro.

## Alternativas descartadas

| Alternativa | Por que não |
|-------------|-------------|
| Horas por dia da semana (7 valores fixos) | Não representa 12x36, 4x2 nem 5x1 |
| Tipos fixos no código (6x1, 12x36...) | Cada formato novo exigiria mudança de código e de banco |
| Usar a escala de turno (quatro horários) como jornada | A escala não tem vigência (#226) nem dias, e hoje não entra no cálculo |
| Escala planejada dia a dia, lançada pelo RH | Cobre qualquer caso, mas exige lançamento contínuo de cada pessoa |

## Consequências

- Formato irregular, que não se repete, continua sem representação.
- Turno que atravesse a meia-noite exige decisão nova: o sistema trata cada dia do calendário em separado.
- A versão anterior da aplicação sobe contra o banco migrado (só há colunas novas), mas ignora o padrão e volta a calcular carga ÷ 5.

Regras e critérios na [spec](../specs/2026-12-padrao-de-jornada.md).
