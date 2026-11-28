-- Cargo passa a ser só o tipo (grupo): um cargo genérico por tipo, sem título livre (decisão de 2026-11-24).
-- Aditiva até a remoção dos cargos antigos, e só depois de religar os funcionários a um cargo genérico.
-- A coluna titulo fica, preenchida com o nome do tipo, para o contrato da API só crescer.

ALTER TABLE cargos ADD COLUMN ativo BOOLEAN NOT NULL DEFAULT TRUE;

-- 1) um cargo genérico por tipo (reaproveita o que já tiver exatamente o nome do tipo)
INSERT INTO cargos (grupo, titulo)
SELECT t.grupo, t.titulo
  FROM (VALUES ('GERENCIA', 'Gerência'),
               ('LIDERANCA', 'Liderança'),
               ('ADMINISTRATIVO', 'Administrativo'),
               ('OPERACIONAL', 'Operacional')) AS t (grupo, titulo)
 WHERE NOT EXISTS (SELECT 1 FROM cargos c WHERE c.grupo = t.grupo AND c.titulo = t.titulo);

-- 2) cada funcionário passa para o cargo genérico do tipo que já tinha
UPDATE funcionarios f
   SET cargo_id = generico.id
  FROM cargos antigo
  JOIN (VALUES ('GERENCIA', 'Gerência'),
               ('LIDERANCA', 'Liderança'),
               ('ADMINISTRATIVO', 'Administrativo'),
               ('OPERACIONAL', 'Operacional')) AS t (grupo, titulo) ON t.grupo = antigo.grupo
  JOIN cargos generico ON generico.grupo = t.grupo AND generico.titulo = t.titulo
 WHERE f.cargo_id = antigo.id
   AND antigo.id <> generico.id;

-- 3) os cargos antigos, com título livre, já sem ninguém vinculado
DELETE FROM cargos c
 USING (VALUES ('GERENCIA', 'Gerência'),
               ('LIDERANCA', 'Liderança'),
               ('ADMINISTRATIVO', 'Administrativo'),
               ('OPERACIONAL', 'Operacional')) AS t (grupo, titulo)
 WHERE c.grupo = t.grupo
   AND c.titulo <> t.titulo;

-- 4) a regra passa a valer no banco: um cargo por tipo e o título é sempre o nome do tipo
ALTER TABLE cargos DROP CONSTRAINT uk_cargo_titulo_grupo;
ALTER TABLE cargos ADD CONSTRAINT uk_cargo_grupo UNIQUE (grupo);
ALTER TABLE cargos ADD CONSTRAINT ck_cargos_titulo_do_tipo CHECK (
    titulo = CASE grupo
                 WHEN 'GERENCIA' THEN 'Gerência'
                 WHEN 'LIDERANCA' THEN 'Liderança'
                 WHEN 'ADMINISTRATIVO' THEN 'Administrativo'
                 WHEN 'OPERACIONAL' THEN 'Operacional'
             END);
