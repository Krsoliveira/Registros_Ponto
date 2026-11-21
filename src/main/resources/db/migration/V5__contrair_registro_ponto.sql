-- T4c da spec do registro imutavel: contrair. Com a V4 ja aplicada (todas as marcacoes tem NSR e hash),
-- as colunas novas passam a ser obrigatorias e o banco passa a garantir as regras que a aplicacao ja cumpre.
-- Se algum dado violar uma regra, a migracao falha inteira (transacional) e nada muda: corrigir e subir de novo.
-- Faca backup (pg_dump) e confira a restauracao antes: docs/ensaios/2026-11-rollback-da-v4.md.

ALTER TABLE registros_ponto ALTER COLUMN nsr SET NOT NULL;
ALTER TABLE registros_ponto ALTER COLUMN estabelecimento_id SET NOT NULL;
ALTER TABLE registros_ponto ALTER COLUMN instante_marcacao SET NOT NULL;
ALTER TABLE registros_ponto ALTER COLUMN instante_gravacao SET NOT NULL;
ALTER TABLE registros_ponto ALTER COLUMN fuso_minutos SET NOT NULL;
ALTER TABLE registros_ponto ALTER COLUMN hash SET NOT NULL;
ALTER TABLE registros_ponto ALTER COLUMN hash_anterior SET NOT NULL;
ALTER TABLE registros_ponto ALTER COLUMN versao_hash SET NOT NULL;
ALTER TABLE registros_ponto ALTER COLUMN origem SET NOT NULL;

-- O indice unico parcial da V3 vira restricao UNIQUE completa: o NSR nao se repete no estabelecimento.
DROP INDEX ux_registros_ponto_estabelecimento_nsr;
ALTER TABLE registros_ponto ADD CONSTRAINT uk_registros_ponto_estabelecimento_nsr UNIQUE (estabelecimento_id, nsr);

-- hora_marcacao e o espelho da hora local: instante UTC mais o fuso gravado (decisao da T4).
ALTER TABLE registros_ponto
    ADD CONSTRAINT ck_registros_ponto_hora_local
        CHECK (hora_marcacao = (instante_marcacao AT TIME ZONE 'UTC') + make_interval(mins => fuso_minutos));

-- O CPF pode faltar so nas marcacoes migradas (RN-11, P7).
ALTER TABLE registros_ponto
    ADD CONSTRAINT ck_registros_ponto_cpf_obrigatorio CHECK (origem = 'MIGRADA' OR cpf IS NOT NULL);
