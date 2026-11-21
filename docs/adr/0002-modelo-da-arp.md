# ADR-0002: Modelo do registro de ponto (ARP): NSR, hash e imutabilidade

- **Status**: Aceita (aprovada por Kaique em 2026-11-20)
- **Data**: 2026-11-20
- **Spec**: `docs/specs/2026-11-rep-p-registro-imutavel.md` (RN-01, RN-02, RN-04, RN-05, RN-06, RN-11)
- **Fonte das regras**: Portaria MTP 671/2021, Anexo IX (lida em portal não oficial; confirmar no DOU)

## Contexto
A marcação precisa ter valor legal: número sequencial sem lacuna (NSR), hash, hora com fuso e nenhuma possibilidade de alteração ou remoção. Hoje ela é uma linha mutável sem nada disso. As decisões abaixo congelam o schema do PostgreSQL e são caras de desfazer depois que houver dados reais, por isso ficam registradas antes do código.

## Decisões

### 1. NSR sem lacunas: contador por estabelecimento, em linha bloqueada
O NSR vem de um contador na linha do estabelecimento, incrementado com `SELECT ... FOR UPDATE` **na mesma transação** que grava a marcação. Se a gravação falha, o incremento reverte junto.

| Alternativa | Por que não |
|---|---|
| `SEQUENCE` do PostgreSQL | Não reverte: um erro deixa um buraco, o que a regra proíbe |
| `MAX(nsr)+1` com índice único | Duas marcações simultâneas colidem; exige repetição e ainda deixa janela de erro |
| Advisory lock | Equivalente ao bloqueio de linha, mas invisível no schema e mais difícil de testar |

Ordem de bloqueio fixa para evitar deadlock: **funcionário** (#51), depois **estabelecimento**.

### 2. Hash encadeado em SHA-256 com serialização canônica
Cada marcação guarda `hash` e `hash_anterior`. O hash é calculado com `java.security.MessageDigest` (sem criptografia própria) sobre uma serialização **canônica** e versionada: campos fixos em ordem fixa, UTF-8, separador definido, instante em UTC. A coluna `versao_hash` permite mudar a fórmula sem invalidar o passado.

| Alternativa | Por que não |
|---|---|
| Hash isolado por marcação (o mínimo da portaria) | Não detecta remoção nem reordenação; o encadeamento é uma garantia a mais que o custo justifica |
| Árvore de Merkle ou ancoragem externa | Complexidade sem demanda legal; pode vir depois sem refazer o encadeamento |
| Blockchain | Custo e dependência sem benefício sobre o encadeamento simples |

### 3. Imutabilidade em três camadas
1. **API**: não existe rota que altere ou apague marcação.
2. **Entidade**: `@Immutable` e sem setters públicos nas marcações e eventos.
3. **Banco** (a que importa): o papel da aplicação recebe só `INSERT` e `SELECT` nessas tabelas, e um gatilho `BEFORE UPDATE OR DELETE` levanta exceção mesmo para o dono. As migrações rodam com um papel dono separado.

| Alternativa | Por que não |
|---|---|
| Só gatilho | Quem tem o papel dono ainda poderia desligá-lo sem ninguém notar na aplicação |
| Só permissão do papel | Falha silenciosa se alguém conceder `UPDATE` por engano |

### 4. Tempo com fuso
`instante_marcacao` e `instante_gravacao` em `timestamptz` (UTC no banco) mais `fuso_minutos` (deslocamento) em cada linha. A tela mostra no fuso do estabelecimento. Substitui o `LocalDateTime` atual, que perde o fuso.

### 5. Trilha e tratamento em tabelas próprias
`evento_arp` (cadastros, ajuste de relógio) e `tratamento_marcacao` (incluir ou desconsiderar) são tabelas de só inserção, com as mesmas três camadas. O tratamento referencia o NSR e **nunca** altera a marcação original.

### 6. Migração dos dados legados em código Java
A migração que dá NSR e hash às marcações existentes é uma migração Java do Flyway (`BaseJavaMigration`), ordenada por `hora_marcacao` e depois `id`, usando a **mesma serialização** do código da aplicação. Fazer em SQL puro exigiria a extensão `pgcrypto` e uma segunda implementação da fórmula, que poderia divergir.

## Consequências
- **Positivas**: NSR sem buraco, adulteração detectável, imutabilidade verificável por teste, uma só fórmula de hash.
- **Custos**: as marcações do mesmo estabelecimento passam a ser serializadas (com 30 pessoas é folgado; revisar se o volume crescer duas ordens de grandeza); dois papéis de banco para operar e testar (os testes de integração sobem os dois no Testcontainers); mudar a fórmula do hash exige nova `versao_hash`.
- **Riscos**: migração dos legados é destrutiva se mal feita, por isso vai em PR próprio, com backup e rollback ensaiado; ordem de bloqueio errada gera deadlock, coberta por teste paralelo.
- **Fora desta decisão**: assinatura digital e custódia do certificado (ADR-0003, depende da P1 da spec de arquivos fiscais).
