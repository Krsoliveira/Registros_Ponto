-- T4a da spec do registro imutável: NSR, hash encadeado, instantes com fuso e identificação na marcação.
-- Migração ADITIVA (expandir): só acrescenta colunas nulas e um índice. Nada é alterado nem apagado; as
-- marcações existentes continuam como estão até a V4 preenchê-las e a V5 contrair as restrições.
-- Ver docs/adr/0002-modelo-da-arp.md (incluindo o adendo com o hash v1).

-- Contador e último hash vivem na linha do estabelecimento, atualizados na mesma transação da marcação.
ALTER TABLE estabelecimentos ADD COLUMN fuso VARCHAR(40) NOT NULL DEFAULT 'America/Sao_Paulo';
ALTER TABLE estabelecimentos ADD COLUMN nsr_atual BIGINT NOT NULL DEFAULT 0;
ALTER TABLE estabelecimentos
    ADD COLUMN ultimo_hash VARCHAR(64) NOT NULL DEFAULT '0000000000000000000000000000000000000000000000000000000000000000';
ALTER TABLE estabelecimentos ADD CONSTRAINT ck_estabelecimentos_nsr_atual CHECK (nsr_atual >= 0);
ALTER TABLE estabelecimentos ADD CONSTRAINT ck_estabelecimentos_ultimo_hash CHECK (ultimo_hash ~ '^[0-9a-f]{64}$');

-- Colunas novas, todas nulas por enquanto (as marcações antigas não as têm).
ALTER TABLE registros_ponto ADD COLUMN nsr BIGINT;
ALTER TABLE registros_ponto ADD COLUMN estabelecimento_id BIGINT;
ALTER TABLE registros_ponto ADD COLUMN cpf VARCHAR(11);
ALTER TABLE registros_ponto ADD COLUMN instante_marcacao TIMESTAMPTZ;
ALTER TABLE registros_ponto ADD COLUMN instante_gravacao TIMESTAMPTZ;
ALTER TABLE registros_ponto ADD COLUMN fuso_minutos SMALLINT;
ALTER TABLE registros_ponto ADD COLUMN hash VARCHAR(64);
ALTER TABLE registros_ponto ADD COLUMN hash_anterior VARCHAR(64);
ALTER TABLE registros_ponto ADD COLUMN versao_hash SMALLINT;
ALTER TABLE registros_ponto ADD COLUMN origem VARCHAR(10);

ALTER TABLE registros_ponto
    ADD CONSTRAINT fk_registros_ponto_estabelecimento FOREIGN KEY (estabelecimento_id) REFERENCES estabelecimentos (id);
ALTER TABLE registros_ponto ADD CONSTRAINT ck_registros_ponto_nsr CHECK (nsr IS NULL OR nsr >= 1);
ALTER TABLE registros_ponto ADD CONSTRAINT ck_registros_ponto_cpf CHECK (cpf IS NULL OR cpf ~ '^[0-9]{11}$');
ALTER TABLE registros_ponto ADD CONSTRAINT ck_registros_ponto_hash CHECK (hash IS NULL OR hash ~ '^[0-9a-f]{64}$');
ALTER TABLE registros_ponto
    ADD CONSTRAINT ck_registros_ponto_hash_anterior CHECK (hash_anterior IS NULL OR hash_anterior ~ '^[0-9a-f]{64}$');
ALTER TABLE registros_ponto ADD CONSTRAINT ck_registros_ponto_origem CHECK (origem IS NULL OR origem IN ('NOVA', 'MIGRADA'));
-- A gravação nunca é anterior à marcação (CA-03).
ALTER TABLE registros_ponto
    ADD CONSTRAINT ck_registros_ponto_gravacao_apos_marcacao
        CHECK (instante_gravacao IS NULL OR instante_marcacao IS NULL OR instante_gravacao >= instante_marcacao);

-- O NSR não se repete dentro do estabelecimento. Parcial porque as marcações antigas ainda não têm NSR;
-- a V5 acrescenta o NOT NULL depois que a V4 preencher.
CREATE UNIQUE INDEX ux_registros_ponto_estabelecimento_nsr
    ON registros_ponto (estabelecimento_id, nsr) WHERE nsr IS NOT NULL;
CREATE INDEX ix_registros_ponto_estabelecimento ON registros_ponto (estabelecimento_id);
