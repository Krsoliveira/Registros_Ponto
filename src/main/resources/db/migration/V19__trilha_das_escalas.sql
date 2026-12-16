-- Trilha das escalas: criar, alterar e desativar uma escala (que gera marcacoes declaradas) deixa evento
-- imutavel em evento_arp, com quem fez e os valores. So o CHECK de tipo muda (como na V11); nenhuma linha
-- existente e alterada. Rollback: reverter o codigo; o CHECK mais largo pode ficar, e eventos ja gravados
-- nao se apagam (a trilha e imutavel).

ALTER TABLE evento_arp DROP CONSTRAINT ck_evento_arp_tipo;
ALTER TABLE evento_arp ADD CONSTRAINT ck_evento_arp_tipo
    CHECK (tipo IN ('CONSULTA_LOCALIZACAO', 'INCLUSAO_DE_MARCACAO',
                    'ESCALA_CRIADA', 'ESCALA_ATUALIZADA', 'ESCALA_DESATIVADA'));
