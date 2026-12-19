# ADR-0011: Carga horária semanal com casas decimais

- **Status**: Aceita
- **Data**: 2026-12-19

## Contexto

A carga semanal era um número inteiro no banco, no código e nas telas. A jornada praticada inclui 42,5 horas por semana (42h30), que não cabia.

## Decisão

- Horas decimais, até **2 casas**: 42,5 é 42h30; 37,75 é 37h45. Limite de 1 a 60 horas.
- Banco: `carga_horaria_semanal` em `NUMERIC(5,2)` (V21), em `funcionarios` e `jornada_funcionario`.
- Código: `BigDecimal`. A API devolve `44` para carga inteira e `42.5` para decimal (o campo continua sendo número).
- Cálculo do esperado inalterado: carga dividida por 5 em cada dia útil, com a vigência da data (#147).

## Alternativas descartadas

| Alternativa | Por que não |
|-------------|-------------|
| Guardar minutos inteiros (2550) | Mudaria o significado do campo e o contrato da API |
| Aceitar só meio em meio | Não cobre 37,75 e o ganho de simplicidade é nulo |
| `double` | Comparação de carga e escala imprecisas |

## Consequências

- Nenhum valor existente muda e nenhum saldo é recalculado.
- A versão anterior da aplicação **não sobe** contra o banco migrado (`ddl-auto=validate`), mesmo sem carga decimal. Rollback em [`deploy.md`](../deploy.md), seção 9.
