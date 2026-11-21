-- Papel restrito da aplicacao nos testes (so existe no conteiner descartavel). A V7 concede as permissoes.
CREATE ROLE registro_ponto_app LOGIN PASSWORD 'senha-so-do-conteiner-de-teste'
    NOSUPERUSER NOCREATEDB NOCREATEROLE;
