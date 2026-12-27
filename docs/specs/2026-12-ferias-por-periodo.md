# Férias por período

- **Issue** [#258](https://github.com/Krsoliveira/Registros_Ponto/issues/258)
- **Risco** Alto. Altera a jornada esperada e o schema. A marcação comum continua disponível durante as férias.
- **Decisão** Plano aprovado em 25/12/2026.

## Regras

- **RN-01** RH e administrador com permissão de cadastro podem consultar e cadastrar férias. O início e o fim são inclusivos, com início hoje ou no futuro.
- **RN-02** O cadastro recusa sobreposição e períodos que já contenham marcações originais ou incluídas. O bloqueio do funcionário serializa cadastro e marcação.
- **RN-03** A jornada esperada é zero nos dias de férias, inclusive para jornadas em ciclo. Banco de horas e espelho usam a mesma regra. O espelho identifica os dias.
- **RN-04** A marcação comum e a inclusão pelo próprio funcionário seguem disponíveis durante as férias, sujeitas às demais validações. O espelho e a consulta do RH sinalizam os dias com marcações efetivas durante as férias. As horas trabalhadas entram no saldo, com jornada esperada zero nesses dias.
- **RN-05** O cancelamento informa o primeiro dia fora das férias e o motivo. A data deve estar entre hoje e o fim do período e não pode anteceder o início. Os dias anteriores permanecem válidos.
- **RN-06** Períodos e cancelamentos são preservados no banco. Cada operação registra um evento na mesma transação. Nenhuma marcação original ou cadeia de hash é alterada.

## Aceite e testes

| Regra | Verificação |
| --- | --- |
| RN-01 e RN-02 | `FeriasApiTest` cobre permissões, datas, sobreposição, marcação existente e concorrência |
| RN-03 | `FeriasNaJornadaTest` cobre jornada semanal e em ciclo, e `FeriasApiTest` confere o espelho |
| RN-04 e RN-05 | `FeriasApiTest` verifica marcação, sinalização, permissões e retorno após cancelamento. `InclusaoDeMarcacaoApiTest.inclusaoDuranteFerias` cobre a inclusão com jornada esperada zero. `FeriasNaTelaTest` confere o texto da aba Férias do RH (#276) |
| RN-06 | `FeriasApiTest` verifica bloqueio de alteração pelos papéis da aplicação e do dono |

O formulário da aba cabe no painel em 1280 px e empilha em 390 px. `e2e/ferias-largura.spec.cjs` mede isso (#275).

## Reversão

A V23 adiciona tabelas e tipos de evento. Antes de voltar a aplicação, suspenda novos cadastros e confira os períodos e saldos afetados com o RH. A versão anterior ignora férias no cálculo e não reconhece os novos tipos de evento. Planeje a compatibilidade da leitura da trilha antes de reverter. Preserve os registros e a migração aplicada.

## Fora de escopo

Cadastro retroativo, cálculo de pagamento de férias e integração com folha.
