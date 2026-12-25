// Casca instalável. A API nunca entra no cache: ponto, sessão e relatórios ficam sempre na rede.
// v2: a troca do nome faz o `activate` apagar o cache antigo, que tinha JS e CSS servidos sem perguntar à rede.
const CACHE = 'ponto-estatico-v2';

// Página, script e estilo mudam a cada deploy: vão primeiro à rede (o servidor responde 304 com ETag
// quando nada mudou) e o cache só vale quando a rede cai. Fonte e imagem vêm de /vendor, com versão
// no nome, e podem ser servidas do cache enquanto se revalida.
const REDE_PRIMEIRO = ['document', 'script', 'style'];
const REVALIDA_DEPOIS = ['font', 'image'];

self.addEventListener('install', (evento) => {
  evento.waitUntil(self.skipWaiting());
});

self.addEventListener('activate', (evento) => {
  evento.waitUntil(
    caches
      .keys()
      .then((chaves) =>
        Promise.all(
          chaves.filter((chave) => chave !== CACHE).map((chave) => caches.delete(chave))
        )
      )
      .then(() => self.clients.claim())
  );
});

self.addEventListener('fetch', (evento) => {
  const pedido = evento.request;
  if (pedido.method !== 'GET') return;
  const url = new URL(pedido.url);
  if (url.origin !== self.location.origin) return;
  if (url.pathname.startsWith('/api/') || url.pathname.startsWith('/actuator/')) return;
  if (url.pathname === '/sw.js') return;

  if (pedido.mode === 'navigate' || REDE_PRIMEIRO.includes(pedido.destination)) {
    evento.respondWith(redePrimeiro(pedido));
    return;
  }
  if (REVALIDA_DEPOIS.includes(pedido.destination)) {
    evento.respondWith(enquantoRevalida(pedido));
  }
});

async function redePrimeiro(pedido) {
  const cache = await caches.open(CACHE);
  try {
    const resposta = await fetch(pedido);
    if (resposta && resposta.ok) cache.put(pedido, resposta.clone());
    return resposta;
  } catch (e) {
    const guardada = await cache.match(pedido);
    if (guardada) return guardada;
    throw e;
  }
}

async function enquantoRevalida(pedido) {
  const cache = await caches.open(CACHE);
  const guardada = await cache.match(pedido);
  const atualizar = fetch(pedido)
    .then((resposta) => {
      if (resposta && resposta.ok) cache.put(pedido, resposta.clone());
      return resposta;
    })
    .catch(() => guardada);
  return guardada || atualizar;
}
