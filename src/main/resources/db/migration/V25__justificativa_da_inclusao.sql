-- #195: espaços, tabulações e quebras de linha nas pontas não contam como justificativa.
-- A tabela é imutável. A migração não altera nem apaga registros existentes.
DO $$
DECLARE
    invalidas BIGINT;
BEGIN
    SELECT count(*) INTO invalidas
      FROM tratamento_marcacao
     WHERE char_length(btrim(justificativa, E' \t\r\n')) < 10;
    IF invalidas > 0 THEN
        RAISE EXCEPTION 'Há % justificativa(s) incompatível(is) com o novo CHECK. Consulte a operação antes de migrar.', invalidas;
    END IF;
END
$$;

ALTER TABLE tratamento_marcacao
    DROP CONSTRAINT ck_tratamento_marcacao_justificativa,
    ADD CONSTRAINT ck_tratamento_marcacao_justificativa
        CHECK (char_length(btrim(justificativa, E' \t\r\n')) >= 10);
