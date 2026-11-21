-- T5b da spec do registro imutavel: o papel da aplicacao (registro_ponto_app) so insere e le marcacoes.
-- O dono (que roda o Flyway) cria o schema; a aplicacao conecta com o papel restrito. Ver
-- docs/operacao/papeis-do-banco.md e o adendo do ADR-0002.
--
-- A migracao nao cria o papel (criar papel exige senha, que nao pode ficar no repositorio): se o papel
-- ainda nao existe, nao faz nada, e a aplicacao recusa subir fora do dev (PapelDoBancoGuarda).
-- Tabela imutavel nova (T6, T7) precisa de REVOKE explicito, como o de registros_ponto abaixo.

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname = 'registro_ponto_app') THEN
        GRANT USAGE ON SCHEMA public TO registro_ponto_app;
        GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO registro_ponto_app;
        GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO registro_ponto_app;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public
            GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO registro_ponto_app;
        ALTER DEFAULT PRIVILEGES IN SCHEMA public
            GRANT USAGE, SELECT ON SEQUENCES TO registro_ponto_app;

        -- O historico do Flyway e do dono; a aplicacao nao o toca.
        REVOKE ALL ON flyway_schema_history FROM registro_ponto_app;
        -- Imutavel: so INSERT e SELECT.
        REVOKE UPDATE, DELETE, TRUNCATE ON registros_ponto FROM registro_ponto_app;
    END IF;
END
$$;
