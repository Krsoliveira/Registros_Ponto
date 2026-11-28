# Jornada esperada: carga com vigência e feriados

Issues: #147 (carga com vigência), #148 (feriados). Estado: #147 em revisão; #148 a fazer.

## Problema

O "esperado" de trabalho (banco de horas, resumo do período e painel) era calculado com a carga
semanal **atual** do cadastro, aplicada a todo o histórico. Trocar a carga de 44 h para 30 h mudava
o saldo de meses passados. Feriados não existiam: um feriado em dia de semana contava como dia
devido e o saldo ficava negativo.

## Regras

- **RN-1** O esperado de um período é a soma, dia a dia, da carga semanal vigente naquele dia
  dividida por 5, só nos dias úteis (segunda a sexta; com a #148, menos os feriados). Sem troca de
  carga e sem feriado, uma semana de segunda a domingo dá exatamente a carga semanal.
- **RN-2** A carga semanal tem vigência. A carga nova vale a partir de **hoje ou de uma data
  futura**; data no passado é recusada (400) e nada do cadastro muda.
- **RN-3** O passado não é recalculado: cada dia usa a carga que valia nele.
- **RN-4** Duas alterações para a mesma data: vale a última. Salvar sem mudar a carga não cria
  vigência.
- **RN-5** Carga entre 1 e 60 horas, no cadastro e na alteração (o banco também impõe).
- **RN-6** Cada vigência guarda quando e por quem foi registrada.
- **RN-7** Na migração, cada funcionário recebe a carga atual vigente desde 1900-01-01: nenhum saldo
  muda no dia da implantação.
- **RN-8** A API mostra a carga de **hoje** e, se houver, a próxima já agendada
  (`proximaCargaHorariaSemanal`, `proximaCargaVigenteDesde`). Campos só acrescentados.

Efeito colateral aceito na unificação (RN-1): o resumo do período deixou de usar "carga × semanas
do período" (que contava semana parcial como cheia e um mês como 4,3 semanas) e passou a usar o
mesmo esperado do banco de horas. As horas extras do painel comparam com o esperado da semana
inteira, de segunda a domingo.

## Critérios de aceite

- **CA-1** (RN-2) Carga agendada para daqui a uma semana: a resposta mostra a carga de hoje e a
  próxima; o esperado do banco de horas não muda.
- **CA-2** (RN-3) Carga trocada hoje: só o dia de hoje muda no esperado; os dias anteriores
  continuam com a carga de antes.
- **CA-3** (RN-2) Data no passado: 400, nenhuma vigência gravada e nenhum outro campo alterado.
- **CA-4** (RN-5, RN-7) Cadastro com carga 0 ou 61: 400; com 30: vigência inicial desde sempre.
- **CA-5** (RN-7) A V14 cria uma vigência por funcionário com a carga atual; o banco recusa carga
  fora de 1–60 e duas vigências na mesma data.

## Testes

| CA | Teste |
|----|-------|
| RN-1 | `CalculoDaJornadaTest` (semana cheia, fim de semana, troca no meio da semana, dia não útil) |
| RN-2, RN-4, RN-6 | `JornadaServicoTest` |
| CA-1 a CA-4 | `JornadaComVigenciaApiTest` |
| CA-5 | `MigracaoJornadaComVigenciaTest` |

## Fora de escopo

- Escala por dia da semana (ex.: sábado meio período) e jornada 12×36 (#149): o esperado continua
  segunda a sexta.
- Adicional por trabalho em feriado (a #148 só sinaliza).
- Tela de histórico das vigências (o histórico fica no banco; a tela mostra a atual e a agendada).
