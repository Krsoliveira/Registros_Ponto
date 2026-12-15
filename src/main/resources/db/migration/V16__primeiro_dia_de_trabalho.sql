-- Primeiro dia de trabalho: esperado proporcional na semana de admissao (spec 2026-12-inicio-de-jornada).

ALTER TABLE funcionarios
    ADD COLUMN primeiro_dia_de_trabalho DATE;

-- Quem ja existe recebe o menor entre o cadastro e a primeira marcacao (hora_marcacao e a hora local):
-- assim nenhum dia com marcacao some do esperado e nenhum saldo historico muda. Sem nenhuma das duas
-- datas, vale desde sempre.
UPDATE funcionarios f
   SET primeiro_dia_de_trabalho = COALESCE(
           LEAST(
               f.data_cadastro,
               (SELECT MIN(CAST(r.hora_marcacao AS DATE))
                  FROM registros_ponto r
                 WHERE r.funcionario_id = f.id)),
           DATE '1900-01-01')
 WHERE f.primeiro_dia_de_trabalho IS NULL;

ALTER TABLE funcionarios
    ALTER COLUMN primeiro_dia_de_trabalho SET NOT NULL;

ALTER TABLE funcionarios
    ALTER COLUMN primeiro_dia_de_trabalho SET DEFAULT DATE '1900-01-01';
