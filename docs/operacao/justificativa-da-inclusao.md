# Justificativa de inclusão no banco

A V25 exige ao menos dez caracteres após retirar espaços, tabulações e quebras de linha das pontas. O serviço mantém suas validações adicionais de texto. A migração não altera as inclusões existentes.

Antes da publicação, uma conexão de leitura pode consultar somente a contagem de registros incompatíveis.

```sql
SELECT count(*) AS justificativas_incompativeis
FROM tratamento_marcacao
WHERE char_length(btrim(justificativa, E' \t\r\n')) < 10;
```

Se a contagem for positiva, interrompa a publicação e avalie a situação com a operação e o RH. A tabela é imutável, inclusive para o dono. A V25 falha sem alterar os registros. O ajuste da restrição pode bloquear escritas durante a validação da tabela.

## Reversão

A aplicação anterior é compatível com a restrição. Se for necessário restaurar o CHECK anterior, faça uma nova migração Flyway com a definição da V11. Preserve a V25 aplicada e os registros.
