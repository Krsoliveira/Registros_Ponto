-- #79a: perfil AUDITOR (somente leitura). So o CHECK de usuarios muda.
-- permissoes_perfil NAO aceita AUDITOR de proposito: o auditor nunca recebe permissao de cadastro, e o banco
-- recusa uma linha dessas mesmo que a aplicacao tente.

ALTER TABLE usuarios DROP CONSTRAINT ck_usuarios_perfil;
ALTER TABLE usuarios ADD CONSTRAINT ck_usuarios_perfil CHECK (perfil IN ('ADMIN', 'RH', 'FUNCIONARIO', 'AUDITOR'));
