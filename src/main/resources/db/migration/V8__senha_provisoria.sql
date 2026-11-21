-- #20: senha inicial aleatoria e troca obrigatoria no primeiro acesso.
-- senha_provisoria: a senha foi definida por outra pessoa (cadastro ou redefinicao) e precisa ser trocada.
-- Os usuarios que ja existem entram com TRUE: ate aqui ninguem podia trocar a propria senha, entao todas
-- foram definidas pelo RH ou eram a propria matricula. Sem DEFAULT depois: quem cria usuario decide.
-- senha_alterada_em: tokens emitidos antes deste instante deixam de valer (troca ou redefinicao).

ALTER TABLE usuarios ADD COLUMN senha_provisoria BOOLEAN NOT NULL DEFAULT TRUE;
ALTER TABLE usuarios ALTER COLUMN senha_provisoria DROP DEFAULT;
ALTER TABLE usuarios ADD COLUMN senha_alterada_em TIMESTAMPTZ;
