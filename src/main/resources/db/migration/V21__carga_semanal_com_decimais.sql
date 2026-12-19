-- A carga horaria semanal passa a aceitar casas decimais (42,5 = 42h30; ate duas casas, ex.: 37,75).
-- Alarga o tipo de INTEGER para NUMERIC(5,2): todo valor existente continua o mesmo (44 vira 44.00) e
-- nenhum saldo muda. O CHECK de 1 a 60 horas da jornada_funcionario continua valendo.
-- Rollback: a versao anterior NAO sobe contra este schema (ddl-auto=validate), mesmo sem nenhuma
-- carga decimal. Voltar so o codigo nao basta: ver docs/deploy.md, secao 9.

ALTER TABLE funcionarios ALTER COLUMN carga_horaria_semanal TYPE NUMERIC(5,2);
ALTER TABLE jornada_funcionario ALTER COLUMN carga_horaria_semanal TYPE NUMERIC(5,2);
