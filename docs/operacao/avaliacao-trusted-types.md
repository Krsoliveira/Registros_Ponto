# Avaliação de Trusted Types

## Resultado

Antes da #271, o Chromium em modo de relatório registrou violações em 14 locais distintos durante os fluxos fictícios de administrador, RH, funcionário e auditor. A imposição em ambiente de teste fez o histórico do funcionário falhar. A #271 migrou a renderização e habilitou Trusted Types na CSP.

Na versão anterior à #271, os locais observados estavam em `dashboard.js` nas linhas 212, 217, 239, 263, 264, 297, 589, 616, 1204, 1808, 1907 e 2002, e em `acessos.js` nas linhas 128 e 132. São pontos observados nesses fluxos, não um inventário completo.

## Reprodução

Na pasta `e2e`, execute os testes com a variável `TESTAR_TRUSTED_TYPES=report` e o projeto `com-csp`. O servidor de teste envia a política em modo de relatório e registra os locais no resultado. O valor `enforce` ativa a imposição apenas nesse servidor de teste e pode fazer os testes falharem.

## Plano aplicado na #271

1. Migrar inserções de texto e limpeza para `textContent` ou `replaceChildren`. Revisar os fragmentos HTML restantes e os auxiliares compartilhados.
2. Se ainda houver HTML dinâmico indispensável, avaliar uma política restrita com sanitização adequada. Uma política que apenas devolve a entrada elimina a proteção.
3. Validar os fluxos de todos os perfis, testar no navegador com e sem imposição e verificar compatibilidade nos navegadores suportados.
4. Avaliar a política em relatório antes de propor a mudança da CSP de produção. A reversão consiste em retirar a diretiva de imposição, preservando as correções de renderização.

A adoção exige aprovação do plano de mudança da CSP. A aplicação atual usa `innerHTML` em vários fluxos, portanto ativar a diretiva imediatamente pode interromper telas.
