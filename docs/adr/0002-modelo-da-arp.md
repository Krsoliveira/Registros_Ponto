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
- **Fora desta decisão**: assinatura digital e custódia do certificado (ADR-0007, depende da P1 da spec de arquivos fiscais).

## Adendo (2026-11-21): hash v1, contador, relógio e zona de negócio
Detalha as decisões 1, 2 e 4 para a T4a da spec do registro imutável. Plano aprovado por Kaique em 2026-11-21 (issue #24).

### Serialização canônica do hash v1
Nove campos, nesta ordem, separados por `|`, em UTF-8, sem quebra de linha:

| # | Campo | Forma |
|---|---|---|
| 1 | versão | o texto `v1` |
| 2 | NSR | decimal, sem zeros à esquerda |
| 3 | CPF | 11 dígitos, ou vazio nas marcações migradas sem CPF |
| 4 | instante da marcação | UTC, `yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'` (sempre 6 casas de fração) |
| 5 | fuso | deslocamento em minutos, com sinal (`-180`) |
| 6 | instante da gravação | mesmo formato do campo 4 |
| 7 | tipo | nome do enum (`ENTRADA`, `SAIDA_FINAL`...) |
| 8 | documento do estabelecimento | CNPJ ou CPF do empregador, sem pontuação, maiúsculo |
| 9 | hash anterior | 64 hexadecimais minúsculos |

O resultado é o SHA-256 em 64 hexadecimais minúsculos. Nenhum campo pode conter `|` (todos têm forma fechada). A primeira marcação de cada estabelecimento usa 64 zeros como hash anterior.

- **Documento e não o id do estabelecimento**: o id é interno e pode mudar numa restauração; o documento é estável e é o que aparece no comprovante.
- **Microssegundos**: o banco guarda microssegundos e o Java, nanossegundos. Os instantes são truncados para microssegundos **antes** de gravar e de calcular o hash, senão a verificação divergiria de um byte arredondado.
- **Mudar a fórmula** exige nova `versao_hash`; marcações antigas continuam verificáveis pela versão que carregam.

### Contador e último hash no estabelecimento
`nsr_atual` e `ultimo_hash` vivem na linha do estabelecimento e são atualizados **na mesma transação** da marcação, com a linha bloqueada. A verificação da cadeia cruza os dois com a última marcação: apagar a última marcação (que não quebra nenhum elo seguinte) também é detectado.

### Relógio e zona de negócio
- Há **uma zona de negócio** (`app.fuso`, padrão `America/Sao_Paulo`). O "agora" do código vem de um `Clock` nessa zona, e não mais do relógio do servidor: um servidor em UTC gravaria a hora local errada e o "hoje" do banco de horas ficaria deslocado em 3 horas.
- `hora_marcacao` continua sendo a **hora local** (espelho), igual ao instante UTC mais `fuso_minutos` (a T4c impõe isso por restrição). O deslocamento é gravado por marcação, nunca derivado depois.
- Nesta etapa o estabelecimento só aceita `fuso` igual à zona de negócio. Vários fusos ficam fora do escopo (premissa P4: um estabelecimento no início).
- Imutabilidade no banco continua sendo a T5.

## Adendo (2026-11-21): imutabilidade no banco (T5)
Detalha a decisão 3. Plano aprovado por Kaique em 2026-11-21.

- **Gatilho (V6)**: a função genérica `bloquear_alteracao()` e dois gatilhos em `registros_ponto` (`UPDATE`/`DELETE` por linha e `TRUNCATE`), que disparam até para o dono e para superusuário.
- **Dois papéis (V7)**: o dono roda o Flyway; a aplicação usa `registro_ponto_app`, sem `UPDATE`, `DELETE` nem `TRUNCATE` em `registros_ponto`. A V7 só concede se o papel já existe (criar papel exige senha, que não vai ao repositório). Procedimento em `docs/operacao/papeis-do-banco.md`.
- **Guarda na subida**: `PapelDoBancoGuarda` consulta as permissões do papel em uso e **recusa subir** se ele for superusuário ou puder `UPDATE`, `DELETE` ou `TRUNCATE` nas marcações. Só o perfil `dev` apenas avisa, porque a integração do Spring com o Compose impõe as credenciais do dono do contêiner.
- **Consequência**: configurar a aplicação com o dono do banco, ou conceder permissão por engano, deixa de ser silencioso.
- **Trilha (T6a, V9)**: `evento_arp` com as mesmas duas camadas (gatilho e permissão do papel); a guarda confere as duas tabelas imutáveis (`PapelDoBancoGuarda.TABELAS_IMUTAVEIS`). O evento é gravado na mesma transação da operação (`Propagation.MANDATORY`): se falhar, a operação falha. Não guarda coordenada nem IP.
- **Em aberto**: descarte da coordenada após 7 anos (#81). O gatilho hoje bloqueia tudo; uma exceção estreita (papel de retenção anulando só latitude e longitude) depende dessa decisão.
