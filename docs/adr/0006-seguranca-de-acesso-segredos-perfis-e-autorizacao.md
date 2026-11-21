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
- **Riscos abertos**: o último ADMIN ainda pode desativar a si mesmo e bloquear o sistema; a senha inicial do funcionário ainda é a matrícula (#20); falta rate limiting no login (#19).
- Antes de usar em ambiente real: rotacionar o `JWT_SECRET`, trocar a senha do `admin` se ela já foi `admin123` e auditar os administradores existentes (`SELECT login, perfil FROM usuarios WHERE perfil = 'ADMIN'`).
