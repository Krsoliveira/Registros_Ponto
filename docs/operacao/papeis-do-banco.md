# Papéis do banco de dados

A imutabilidade das marcações (RN-05) tem duas camadas no banco, e a segunda depende de **dois papéis**:

| Papel | Quem usa | Pode |
|-------|----------|------|
| `registro_ponto` (dono) | **Só o Flyway** (migrações) | Tudo no schema |
| `registro_ponto_app` | **A aplicação** | `SELECT` e `INSERT` em `registros_ponto`; `SELECT`, `INSERT`, `UPDATE` e `DELETE` nas demais tabelas |

Além da permissão, um gatilho (V6) recusa `UPDATE`, `DELETE` e `TRUNCATE` em `registros_ponto` até para o dono.
Se alguém conceder `UPDATE` ao papel da aplicação por engano, a **guarda** (`PapelDoBancoGuarda`) recusa subir.

## Criar o papel da aplicação (uma vez por banco, antes da primeira subida)

Rode como o dono (ou outro superusuário), com a senha vinda do seu cofre de segredos, **nunca** do repositório:

```sql
CREATE ROLE registro_ponto_app LOGIN PASSWORD '<senha-do-cofre>'
    NOSUPERUSER NOCREATEDB NOCREATEROLE;
```

A migração V7 concede as permissões **se o papel já existir**. Se o papel for criado depois da V7 ter rodado
(ambiente já existente), aplique o bloco da V7 à mão, como dono:

```sql
GRANT USAGE ON SCHEMA public TO registro_ponto_app;
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO registro_ponto_app;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO registro_ponto_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT, INSERT, UPDATE, DELETE ON TABLES TO registro_ponto_app;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE, SELECT ON SEQUENCES TO registro_ponto_app;
REVOKE ALL ON flyway_schema_history FROM registro_ponto_app;
REVOKE UPDATE, DELETE, TRUNCATE ON registros_ponto FROM registro_ponto_app;
REVOKE UPDATE, DELETE, TRUNCATE ON evento_arp FROM registro_ponto_app;          -- V9
REVOKE UPDATE, DELETE, TRUNCATE ON tratamento_marcacao FROM registro_ponto_app; -- V11
REVOKE UPDATE, DELETE, TRUNCATE ON desconsideracao_marcacao FROM registro_ponto_app; -- V20
```

Toda tabela imutável nova tem o seu REVOKE na própria migração **e** uma linha neste bloco: o `GRANT … ON ALL
TABLES` acima devolveria UPDATE e DELETE a ela se o papel fosse criado depois. (Os gatilhos `bloquear_alteracao()`
continuam barrando a alteração; o REVOKE é a segunda barreira.)

## Variáveis de ambiente

| Variável | Papel |
|----------|-------|
| `DB_URL`, `DB_USER`, `DB_PASSWORD` | Conexão da **aplicação**: use `registro_ponto_app` |
| `DB_OWNER_USER`, `DB_OWNER_PASSWORD` | Conexão do **Flyway**: use o dono |
| `FLYWAY_URL` | Opcional; padrão é `DB_URL` |

Sem `DB_OWNER_*`, o Flyway usa o mesmo papel da aplicação. Fora do perfil `dev` isso só funciona se o papel da
aplicação conseguir migrar, o que o torna capaz de alterar marcações, e a guarda **recusa subir**.
Mensagem esperada nesse caso: `O papel de banco '...' da aplicação não pode alterar registros imutáveis`.

## Dev local

O perfil `dev` conecta com o dono do contêiner do Compose (a integração do Spring com o Compose impõe as
credenciais do contêiner) e a guarda só **avisa**. O papel restrito é provado nos testes de integração, que
rodam como `registro_ponto_app`.

## Tabelas imutáveis novas (T6, T7)

Cada tabela nova de só inserção precisa, na própria migração: o gatilho `bloquear_alteracao()` e um
`REVOKE UPDATE, DELETE, TRUNCATE ... FROM registro_ponto_app`. A guarda confere `registros_ponto`, `evento_arp`, `tratamento_marcacao` e
`desconsideracao_marcacao`; ao criar
outra tabela imutável, acrescente-a a `PapelDoBancoGuarda.TABELAS_IMUTAVEIS` e ao teste.

## O dono ainda pode desligar o gatilho

É o desenho: o dono só roda migração. Registre DDL no log do banco (`log_statement = 'ddl'`) e mantenha a
credencial do dono fora da aplicação em execução. Backup e restauração testados ficam na T9.
