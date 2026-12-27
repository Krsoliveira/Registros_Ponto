-- #223: a coluna do cadastro segue a mesma faixa da jornada com vigência (V14).
-- Confere os dados sem expor funcionários nem corrigir valores automaticamente.
DO $$
DECLARE
    invalidas BIGINT;
BEGIN
    SELECT count(*) INTO invalidas
      FROM funcionarios
     WHERE carga_horaria_semanal NOT BETWEEN 1 AND 60;
    IF invalidas > 0 THEN
        RAISE EXCEPTION 'Carga semanal fora da faixa de 1 a 60 horas em % cadastro(s). Consulte o RH antes de migrar.', invalidas;
    END IF;
END
$$;

-- O PostgreSQL valida também no momento de criar a restrição.
ALTER TABLE funcionarios
    ADD CONSTRAINT ck_funcionarios_carga_semanal
    CHECK (carga_horaria_semanal BETWEEN 1 AND 60);
