-- #149, ADR-0013: a vigencia de jornada pode ter um padrao em ciclo (sabado parcial, 6x1, 12x36).
-- Colunas opcionais: nenhuma linha existente e preenchida e nenhum saldo muda (sem padrao vale a
-- regra de sempre, carga/5 de segunda a sexta).
-- Rollback: a versao anterior sobe contra este schema (so ha colunas novas), mas ignora o padrao.

ALTER TABLE jornada_funcionario
    ADD COLUMN minutos_por_dia     SMALLINT[],
    ADD COLUMN referencia_do_ciclo DATE,
    ADD COLUMN feriado_abate       BOOLEAN,
    ADD CONSTRAINT ck_jornada_funcionario_padrao_completo CHECK (
        (minutos_por_dia IS NULL) = (referencia_do_ciclo IS NULL)
        AND (minutos_por_dia IS NULL) = (feriado_abate IS NULL)),
    ADD CONSTRAINT ck_jornada_funcionario_ciclo CHECK (
        minutos_por_dia IS NULL
        OR (array_ndims(minutos_por_dia) = 1
            AND cardinality(minutos_por_dia) BETWEEN 2 AND 28
            AND array_position(minutos_por_dia, NULL) IS NULL
            AND 0 <= ALL (minutos_por_dia)
            AND 1440 >= ALL (minutos_por_dia)
            AND 0 < ANY (minutos_por_dia)));
