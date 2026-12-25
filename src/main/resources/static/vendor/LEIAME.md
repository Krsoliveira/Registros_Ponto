# Arquivos de terceiros (servidos do próprio domínio)

Nada é carregado de CDN: a CSP do servidor (`default-src 'self'`) não admite origem externa, e cada abertura de
página deixa de enviar o IP do usuário a terceiros (LGPD). Os arquivos vêm do pacote oficial no npm, conferidos
pela integridade que o registro publica (`npm view <pacote> dist.integrity`), e não de um CDN que reprocessa.

| Pasta | Pacote | Versão | Licença | Integridade do pacote (sha512) |
|---|---|---|---|---|
| `chartjs-4.4.4/` | `chart.js` (`dist/chart.umd.js`) | 4.4.4 | MIT | `emICKGBABnxhMjUjlYRR12PmOXhJ2eJjEHL2/dZlWjxRAZT1D8xplLFq5M0tMQK8ja+wBS/tuVEJB5C6r7VxJA==` |
| `bootstrap-icons-1.11.3/` | `bootstrap-icons` (`font/`) | 1.11.3 | MIT | `+3lpHrCw/it2/7lBL15VR0HEumaBss0+f/Lb6ZvHISn1mlK83jjFpooTLsMWbIjJMDjDjOExMsTxnXSIT4k4ww==` |
| `inter-5.1.1/` | `@fontsource-variable/inter` (`files/inter-latin-wght-normal.woff2`) | 5.1.1 | OFL-1.1 | `OpXFTmiH6tHkYijMvQTycFKBLK4X+SRV6tet1m4YOUH7SzIIlMqDja+ocDtiCA72UthBH/vF+3ZtlMr2rN/wIw==` |
| `dompurify-3.5.2/` | `dompurify` (`dist/purify.min.js`) | 3.5.2 | Apache-2.0 | `RvrJuC66vrhoj+qX7KJCM8b4831WYkav0NakRZhnAT283CIBYTfl87wAkqO6r9OPKJDoaNcMexNQRIDW94azOg==` |

Sem avisos de segurança publicados para essas versões (consulta ao banco de advisories do GitHub em 2026-11-24).
Inter: só o subconjunto latino (cobre o português), fonte variável de um arquivo só.

## Como atualizar

1. `npm pack <pacote>@<versão>` numa pasta vazia e conferir o sha512 do `.tgz` com `npm view <pacote>@<versão> dist.integrity`.
2. Copiar os arquivos para uma pasta **com a nova versão no nome** (o cache de um ano é seguro justamente porque o
   endereço muda quando o conteúdo muda) e trocar as referências em `dashboard.html`, `index.html`,
   `trocar-senha.html` e `css/fontes.css`.
3. Atualizar esta tabela, rodar `./mvnw clean verify` e conferir as telas no navegador.
