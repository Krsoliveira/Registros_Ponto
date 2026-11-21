# ADR-0006: Segurança de acesso: segredos, perfis e autorização

- **Status**: Aceita (planos aprovados por Kaique em 2026-11-20; implementada nos PRs #12, #54, #55, #56, #65 e #66)
- **Data**: 2026-11-20

## Contexto
O segredo do JWT e a senha `admin123` estavam no código; um RH conseguia virar administrador; token de funcionário desativado continuava valendo; duas marcações simultâneas gravavam a entrada em dobro; e, sem perfil ativo, a aplicação subia como `dev`. Tudo foi provado com testes contra PostgreSQL real antes de corrigir.

## Decisão
1. **Segredos só do ambiente, com falha na subida.** `JWT_SECRET` (Base64, >= 32 bytes) e `ADMIN_SENHA_INICIAL` (só quando o `admin` ainda não existe). Segredo ausente derruba a subida. O valor antigo do JWT é considerado **queimado** (está no histórico do Git).
2. **Atalhos de desenvolvimento só no `dev` e no `test`.** Chave JWT efêmera e senha gerada do admin (impressa uma vez no log) só valem com `app.seguranca.segredos-efemeros-permitidos=true`. **Não existe perfil padrão**: sem perfil, a configuração é a de produção; o `dev` só liga no `./mvnw spring-boot:run`.
3. **Só ADMIN concede o perfil ADMIN** e só ADMIN altera, desativa ou redefine a senha de outro ADMIN. Quem tem o CRUD de funcionários sem ser ADMIN não muda o próprio perfil. A autorização roda **antes** de qualquer gravação; a negação responde 403 e é registrada em log sem dado pessoal.
4. **Conta desativada perde o acesso na hora.** O filtro do JWT só autentica conta habilitada e não bloqueada; no login, qualquer falha de autenticação (senha errada, usuário inexistente, conta desativada) responde **a mesma 401**, sem revelar a existência nem o estado da conta.
5. **Marcações do mesmo funcionário passam uma por vez**: bloqueio pessimista (`PESSIMISTIC_WRITE`) na linha do funcionário dentro da transação, com prazo de 5 s. Funcionários diferentes não se bloqueiam.
6. **Erro de sistema não é engolido.** Só a recusa prevista de token (inválido, expirado, usuário removido) é tratada e vai para log de depuração; o resto propaga e o erro inesperado é registrado antes do 500 genérico.

## Alternativas descartadas
| Alternativa | Por que não |
|---|---|
| Senha fixa de admin só em dev | Segredo no código; a senha efêmera impressa uma vez cumpre o mesmo papel |
| Manter `spring.profiles.default=dev` | Esquecer o perfil em produção ativaria os atalhos |
| `SEQUENCE` ou `MAX+1` para serializar marcações | Não resolvem a corrida (a restrição única entra com o NSR, ADR-0002) |
| Tratar só o `BadCredentialsException` no login | A conta desativada lança `LockedException` e virava 500 |
| Bloquear por perfil só na interface | O frontend nunca é a única barreira |

## Consequências
- **Custos**: marcações do mesmo funcionário serializam (irrelevante nesta escala); se o bloqueio estourar os 5 s a resposta é o 500 genérico (raro, sem teste).
- **Riscos abertos**: o último ADMIN ainda pode desativar a si mesmo e bloquear o sistema. (A senha inicial igual à matrícula, #20, e o rate limiting no login, #19, foram resolvidos: ver o adendo abaixo.)
- Antes de usar em ambiente real: rotacionar o `JWT_SECRET`, trocar a senha do `admin` se ela já foi `admin123` e auditar os administradores existentes (`SELECT login, perfil FROM usuarios WHERE perfil = 'ADMIN'`).

## Adendo (2026-11-21): limite de login, CORS e senha provisória (#19, #20)
Decididos por Kaique em 2026-11-21.

- **Limite de falhas de login** (#19): três contadores em memória, atrás da porta `ControleDeTentativas`: 20 falhas por IP em 15 min, 5 por login e IP em 15 min, 30 por login em 1 h. 429 com `Retry-After` e a mesma resposta para conta existente ou não. IP do socket, nunca `X-Forwarded-For`. Sem dependência nova; com várias instâncias, trocar a implementação da porta.
- **CORS** (#19): padrão só mesma origem; lista de origens em `CORS_ORIGENS`, só `https` (ou `http` para localhost), sem curinga, validada na subida.
- **Senha provisória** (#20): toda senha definida por outra pessoa (cadastro, redefinição, admin inicial) é provisória. O cadastro sem senha gera uma aleatória, mostrada ao RH uma única vez; nunca a matrícula. Com senha provisória a API recusa tudo (403 `SENHA_PROVISORIA`) exceto `POST /api/auth/trocar-senha`; a trava é no servidor (filtro JWT). A troca exige a senha atual (que conta no limite de tentativas), devolve um token novo e derruba os anteriores (`senha_alterada_em` contra o `iat`, truncado a segundos).
- **Política de senha**: mínimo 10 caracteres, máximo 72 bytes (limite do BCrypt), diferente do login, da matrícula e da senha atual, fora de uma lista de senhas comuns; sem regras de composição (NIST SP 800-63B).
- **Migração V8**: os usuários existentes entram como provisórios (ninguém podia trocar a senha até aqui), inclusive o admin.
- **Contrato**: só cresce (`precisaTrocarSenha` no login, `senhaProvisoria` no cadastro). Exceção aprovada: a senha inicial deixa de ser a matrícula.
- **Adiado**: ativação por link de e-mail (Resend), quando houver infraestrutura de e-mail.
- **Perfil AUDITOR** (#79a): somente leitura. Escrita na API (`POST`, `PUT`, `PATCH`, `DELETE` em `/api/**`) é negada por padrão a quem não é ADMIN, RH ou FUNCIONARIO, o que vale também para rotas futuras; só o login e a troca de senha passam. Só o ADMIN cria ou altera um auditor. O auditor nunca recebe `FUNCIONARIO_CRUD`: a regra é fixa no código, a tela de Permissões não o oferece e o banco recusa uma linha de permissão para ele. **Consulta auditada** (#79b): `GET /api/auditoria/marcacoes` (somente AUDITOR) devolve as marcações com a coordenada, o NSR e o hash, paginadas com teto de 200 e período de no máximo 366 dias, e grava um evento `CONSULTA_LOCALIZACAO` na trilha **na mesma transação**: sem rastro, sem dado (fail-closed). O evento guarda quem, de quem (id e CPF), o período e as contagens, nunca a coordenada nem o IP. A coordenada de outros funcionários deixa de ser exibida ao ADMIN: os campos continuam nas respostas, com `null` e `localizacaoRestrita: true`. O auditor também lê a lista de funcionários (CPF mascarado) e a verificação da cadeia.
