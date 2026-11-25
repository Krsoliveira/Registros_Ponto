-- Uma sessão por usuário: o último login derruba o anterior (decisão de 2026-11-25).
-- O token leva o identificador da sessão (claim "sid"); o que não bate com este valor é recusado.
-- Vazio = nenhuma sessão ativa (nunca entrou ou saiu pelo botão Sair). Aditiva: não muda nenhum dado.
ALTER TABLE usuarios ADD COLUMN sessao_atual UUID;
