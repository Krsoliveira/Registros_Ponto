const { test } = require('node:test');
const assert = require('node:assert/strict');
const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');
const { chromium } = require('playwright');

const raiz = path.resolve(__dirname, '../src/main/resources/static');
const arquivos = {
  '/purify.js': 'vendor/dompurify-3.5.2/purify.min.js',
  '/html-seguro.js': 'js/html-seguro.js',
};

test('Trusted Types bloqueia inserções diretas e preserva os contextos renderizados', async () => {
  const servidor = http.createServer((req, res) => {
    res.setHeader('Content-Security-Policy',
      "default-src 'self'; script-src 'self'; require-trusted-types-for 'script'; trusted-types dompurify");
    if (arquivos[req.url]) {
      res.setHeader('Content-Type', 'text/javascript; charset=utf-8');
      res.end(fs.readFileSync(path.join(raiz, arquivos[req.url])));
    } else if (req.url === '/') {
      res.setHeader('Content-Type', 'text/html; charset=utf-8');
      res.end('<!doctype html><script src="/purify.js"></script><script src="/html-seguro.js"></script>');
    } else {
      res.writeHead(404).end();
    }
  });
  await new Promise(resolve => servidor.listen(0, '127.0.0.1', resolve));
  let navegador;
  try {
    navegador = await chromium.launch();
    const pagina = await navegador.newPage();
    await pagina.goto('http://127.0.0.1:' + servidor.address().port);
    const resultado = await pagina.evaluate(() => {
      const tabela = document.createElement('tbody');
      const selecao = document.createElement('select');
      const div = document.createElement('div');
      let bloqueouHtml = false;
      let bloqueouPolitica = false;
      try { div.innerHTML = '<b>direto</b>'; } catch (erro) { bloqueouHtml = erro instanceof TypeError; }
      try { trustedTypes.createPolicy('indevida', { createHTML: x => x }); }
      catch (erro) { bloqueouPolitica = erro instanceof TypeError; }
      renderizarHtml(tabela, '<tr><td><button data-acao="editar" data-id="1">Nome</button></td></tr>');
      renderizarHtml(selecao, '<option value="1">Primeiro</option>');
      adicionarHtml(selecao, '<option value="2">Segundo</option>');
      renderizarHtml(div, '<b>Seguro</b><img src=x onerror="window.__xss=1">'
        + '<a href="javascript:alert(1)" style="color:red">link</a><script>window.__xss=1</script>');
      return {
        bloqueouHtml, bloqueouPolitica,
        celula: tabela.querySelector('tr td')?.textContent,
        acao: tabela.querySelector('button')?.dataset.acao,
        opcoes: [...selecao.options].map(opcao => opcao.value),
        texto: div.querySelector('b')?.textContent,
        perigosos: div.querySelectorAll('[onerror], [style], a[href], script').length,
      };
    });
    assert.deepEqual(resultado, {
      bloqueouHtml: true, bloqueouPolitica: true, celula: 'Nome', acao: 'editar',
      opcoes: ['1', '2'], texto: 'Seguro', perigosos: 0,
    });
  } finally {
    if (navegador) await navegador.close();
    await new Promise(resolve => servidor.close(resolve));
  }
});
