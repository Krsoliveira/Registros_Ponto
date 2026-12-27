# Limite da carga horária semanal

A V24 exige que `funcionarios.carga_horaria_semanal` fique entre 1 e 60 horas, inclusive. A coluna aceita duas casas decimais. A migração verifica os dados existentes e falha se encontrar valores fora da faixa. Nenhum cadastro, vigência ou marcação é alterado.

## Antes da publicação

O operador pode conferir a quantidade de cadastros fora da faixa com a consulta abaixo, usando uma conexão de leitura no ambiente correspondente.

```sql
SELECT count(*) AS cargas_invalidas
FROM funcionarios
WHERE carga_horaria_semanal NOT BETWEEN 1 AND 60;
```

Se a contagem for positiva, interrompa a publicação e confira os cadastros com o RH pelo fluxo autorizado. A V24 também verifica a faixa durante a execução. O `ALTER TABLE` valida novamente os dados e pode bloquear escritas na tabela enquanto a restrição é criada. Planeje a janela de publicação conforme o volume e a atividade do ambiente.

## Reversão

A versão anterior da aplicação continua compatível com a restrição. Se for necessário removê-la, crie uma nova migração Flyway com `ALTER TABLE funcionarios DROP CONSTRAINT ck_funcionarios_carga_semanal`. Preserve a V24 aplicada e o histórico de jornadas.
