# Jornada esperada: carga com vigência e feriados

Issues: #147 (carga com vigência), #148 (feriados). Estado: #147 entregue (PR #150); #148 em revisão. Admissão parcial: [`2026-12-inicio-de-jornada.md`](2026-12-inicio-de-jornada.md).

## Problema

O "esperado" de trabalho (banco de horas, resumo do período e painel) era calculado com a carga
semanal **atual** do cadastro, aplicada a todo o histórico. Trocar a carga de 44 h para 30 h mudava
o saldo de meses passados. Feriados não existiam: um feriado em dia de semana contava como dia
devido e o saldo ficava negativo.

## Regras

- **RN-1** O esperado de um período é a soma, dia a dia, da carga semanal vigente naquele dia
  dividida por 5, só nos dias úteis (segunda a sexta; com a #148, menos os feriados). Sem troca de
  carga e sem feriado, uma semana de segunda a domingo dá exatamente a carga semanal.
  Quem tem padrão em ciclo segue o ciclo: [`2026-12-padrao-de-jornada.md`](2026-12-padrao-de-jornada.md).
- **RN-2** A carga semanal tem vigência. A carga nova vale a partir de **hoje ou de uma data
  futura**; data no passado é recusada (400) e nada do cadastro muda.
- **RN-3** O passado não é recalculado: cada dia usa a carga que valia nele.
- **RN-4** Duas alterações para a mesma data: vale a última. Salvar sem mudar a carga não cria
  vigência.
- **RN-5** Carga entre 1 e 60 horas, com até 2 casas decimais (ADR-0011), no cadastro e na alteração (o banco também impõe a faixa).
- **RN-6** Cada vigência guarda quando e por quem foi registrada.
- **RN-7** Na migração, cada funcionário recebe a carga atual vigente desde 1900-01-01: nenhum saldo
  muda no dia da implantação.
- **RN-8** A API mostra a carga de **hoje** e, se houver, a próxima já agendada
  (`proximaCargaHorariaSemanal`, `proximaCargaVigenteDesde`). Campos só acrescentados.

### Feriados (#148)

- **RN-9** Os feriados nacionais são calculados pelo sistema, sem cadastro: 1/1, Paixão de Cristo
  (sexta antes da Páscoa), 21/4, 1/5, 7/9, 12/10, 2/11, 15/11, 20/11 (a partir de 2024, Lei
  14.759/2023) e 25/12. Carnaval (segunda e terça), Quarta-feira de Cinzas e Corpus Christi entram
  como **ponto facultativo**, como no calendário federal (Portaria MGI nº 11.460/2025, para 2026).
- **RN-10** O administrador cadastra, por estabelecimento, feriados estaduais, municipais e pontos
  facultativos. Data que já é feriado nacional é recusada; um só feriado ativo por data.
- **RN-11** Feriado (nacional ou do estabelecimento do funcionário) zera o esperado do dia. Ponto
  facultativo **só avisa**: o esperado do dia continua (a folga é decisão da empresa; se der a
  folga, cadastra como feriado).
- **RN-12** Remover um feriado não apaga o registro: guarda quem e quando removeu. O esperado do dia
  volta a contar. Incluir ou remover feriado vale também para dias passados (é correção do
  calendário, não troca de regra).
- **RN-13** O relatório do período lista os feriados e facultativos do período. Trabalho em feriado
  aparece sinalizado; o adicional por feriado não é calculado pelo sistema.
- **RN-14** Só o administrador consulta, cadastra e remove feriados.

Não é parecer jurídico: o calendário estadual e municipal é responsabilidade de quem cadastra.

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
- **CA-6** (RN-9) Páscoa e datas móveis corretas; 2026 tem dez feriados nacionais e quatro
  facultativos; o 20/11 só a partir de 2024.
- **CA-7** (RN-11) Feriado cadastrado num dia útil tira 8 h (carga 40) do esperado de quem é do
  estabelecimento e não muda o de outro; remover devolve.
- **CA-8** (RN-11, RN-13) Facultativo não muda o esperado e aparece no relatório como aviso.
- **CA-9** (RN-13) Marcação em feriado aparece no relatório como trabalho em feriado.
- **CA-10** (RN-10) Data de feriado nacional, data repetida, nome vazio, tipo inválido, ano fora
  de 2000–2100 e estabelecimento inexistente: 400.
- **CA-11** (RN-14) RH, funcionário e auditor recebem 403; sem login, negado.

## Testes

| CA | Teste |
|----|-------|
| RN-1 | `CalculoDaJornadaTest` (semana cheia, fim de semana, troca no meio da semana, dia não útil) |
| RN-2, RN-4, RN-6 | `JornadaServicoTest` |
| CA-1 a CA-4 | `JornadaComVigenciaApiTest` |
| CA-5 | `MigracaoJornadaComVigenciaTest` |
| CA-6 | `CalendarioNacionalTest` |
| RN-11 (em lote, painel) | `CalendarioServicoTest` |
| CA-7 a CA-11 | `FeriadoApiTest` |
| V15 | `MigracaoFeriadosTest` (tipo, um ativo por data, remoção libera a data) |

## Fora de escopo

- Escala por dia da semana (ex.: sábado meio período) e jornada 12×36 (#149): o esperado continua
  segunda a sexta.
- Adicional por trabalho em feriado (a #148 só sinaliza).
- Importar feriados estaduais e municipais de uma base pública (o administrador cadastra).
- Tela de histórico das vigências (o histórico fica no banco; a tela mostra a atual e a agendada).
