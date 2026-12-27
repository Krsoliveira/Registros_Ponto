const { test, expect } = require('@playwright/test');

const ORIGEM = 'http://127.0.0.1:4173';

test.use({ serviceWorkers: 'allow' });

function mesmaOrigem(endereco) {
  const url = new URL(endereco, ORIGEM);
  return url.origin === ORIGEM ? url : null;
}

async function referenciasDaPagina(page) {
  return page.evaluate(() =>
    [...document.querySelectorAll('[href], [src]')]
      .map(elemento => elemento.getAttribute('href') || elemento.getAttribute('src'))
      .filter(Boolean),
  );
}

async function falhasDasReferencias(page) {
  const falhas = [];
  const referencias = await referenciasDaPagina(page);
  for (const referencia of referencias) {
    const url = mesmaOrigem(referencia);
    if (!url) continue;
    const resposta = await page.request.get(url.pathname + url.search);
    if (resposta.status() >= 400) falhas.push(`${resposta.status()} ${url.pathname}`);
  }

  const manifesto = await page.request.get('/manifest.webmanifest');
  if (manifesto.status() >= 400) {
    falhas.push(`${manifesto.status()} /manifest.webmanifest`);
    return falhas;
  }
  const corpo = await manifesto.json();
  for (const icone of corpo.icons) {
    const url = mesmaOrigem(icone.src);
    const resposta = await page.request.get(url.pathname);
    if (resposta.status() >= 400) falhas.push(`${resposta.status()} ${url.pathname}`);
  }
  return falhas;
}

test('a abertura do login não pede recurso próprio com 4xx', async ({ page, context }, info) => {
  test.skip(info.project.name !== 'com-csp', 'O status do recurso não depende da CSP.');

  for (const caminho of ['/index.html', '/esqueci-senha.html', '/trocar-senha.html']) {
    if (caminho === '/trocar-senha.html') {
      await page.addInitScript(() => {
        localStorage.setItem('token', 'sessao-ficticia');
        localStorage.setItem('user', JSON.stringify({ login: 'conta-ficticia', perfil: 'FUNCIONARIO' }));
      });
    }
    const falhas = [];
    const vistos = new Set();
    const ouvir = resposta => {
      const url = mesmaOrigem(resposta.url());
      if (!url) return;
      vistos.add(url.pathname);
      if (resposta.status() >= 400) falhas.push(`${resposta.status()} ${url.pathname}`);
    };
    context.on('response', ouvir);

    await page.goto(caminho);
    await page.waitForLoadState('networkidle');
    await page
      .waitForFunction(async () => {
        if (!navigator.serviceWorker) return true;
        const registro = await navigator.serviceWorker.getRegistration('/');
        return Boolean(registro && (registro.active || registro.installing || registro.waiting));
      }, null, { timeout: 5000 })
      .catch(() => {});

    context.off('response', ouvir);

    expect(new URL(page.url()).pathname, caminho).toBe(caminho);
    expect(falhas, caminho).toEqual([]);
    if (caminho === '/index.html') expect([...vistos], caminho).toContain('/sw.js');
    expect(await falhasDasReferencias(page), caminho).toEqual([]);
  }
});
