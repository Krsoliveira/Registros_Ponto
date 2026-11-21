-- T5a da spec do registro imutavel: o banco recusa alterar ou apagar marcacao (RN-05, CA-06).
-- Gatilho que dispara ate para o dono da tabela e para superusuario; so o dono consegue desligar, com DDL
-- explicito (e DDL aparece no log do banco). A funcao e generica: a trilha (T6) e o tratamento (T7) a reutilizam.
-- A camada de permissao por papel (a aplicacao so com INSERT e SELECT) vem na T5b.
-- Ver docs/adr/0002-modelo-da-arp.md, decisao 3.

CREATE FUNCTION bloquear_alteracao() RETURNS trigger
    LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Registro imutavel: % em % nao e permitido.', TG_OP, TG_TABLE_NAME;
END;
$$;

CREATE TRIGGER trg_registros_ponto_sem_alteracao
    BEFORE UPDATE OR DELETE ON registros_ponto
    FOR EACH ROW EXECUTE FUNCTION bloquear_alteracao();

CREATE TRIGGER trg_registros_ponto_sem_truncate
    BEFORE TRUNCATE ON registros_ponto
    FOR EACH STATEMENT EXECUTE FUNCTION bloquear_alteracao();
