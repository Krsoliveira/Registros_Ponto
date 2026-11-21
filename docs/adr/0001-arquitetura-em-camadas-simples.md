# ADR-0001: Arquitetura em camadas simples

- **Status**: Proposta (aguarda decisão de Kaique; é o estado atual do código, nunca foi decidida formalmente)
- **Data**: 2026-11-20
- **Issue**: #21

## Contexto
O sistema é um monólito Spring Boot com pacotes `controlador`, `servico`, `repositorio`, `modelo`, `dto`, `seguranca` e `config`. As regras de negócio vivem nos serviços e as entidades JPA são usadas direto nos serviços. Isso serviu a um CRUD com poucas regras. O núcleo do REP-P (NSR sem lacunas, hash encadeado, imutabilidade, tratamento de marcações; ADR-0002) traz regras ricas e de valor legal, o que reabre a pergunta: continuar em camadas simples ou isolar o domínio?

## Decisão proposta
1. **Manter as camadas simples** (controlador, serviço, repositório) para o que é CRUD: funcionários, cargos, permissões.
2. **Isolar apenas o núcleo da ARP** num pacote próprio, com a regra pura (cálculo do hash, montagem da serialização canônica, sequência do NSR) testável **sem Spring e sem banco**, e o acesso a dados atrás de uma interface que existe porque há fronteira real (o banco e o teste). Sem abstrações para cada classe.
3. **Reavaliar** a arquitetura quando surgir um segundo consumidor das regras de ponto (por exemplo, geração de AFD e AEJ, spec de comprovante e arquivos fiscais) ou quando um serviço passar a mudar por mais de um motivo.

## Alternativas
| Alternativa | Por que não agora |
|---|---|
| Clean/hexagonal completo em todo o projeto | Cerimônia sem ganho para o CRUD; o princípio do projeto é a menor solução que resolve o problema real |
| Manter tudo nos serviços, sem separar nada | O hash e o NSR exigem teste determinístico e poderiam ficar presos a transação e banco |
| Microsserviço para a ARP | Distribuir cedo multiplica custo operacional; monólito bem modularizado primeiro |

## Consequências
- Uma fronteira nova e pequena, justificada por regra de valor legal, em vez de uma reforma geral.
- Os serviços atuais ficam como estão; refatoração ampla é trabalho à parte.
- **Pendente**: o ADR vira "Aceita" quando Kaique confirmar. Se preferir outro rumo, este documento é reescrito antes do código da T4 da spec do registro imutável.
