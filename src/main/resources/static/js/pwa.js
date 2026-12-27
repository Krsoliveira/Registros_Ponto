// O Trusted Types exige TrustedScriptURL no registro. A política só aceita /sw.js desta origem.
const CAMINHO_DO_SERVICE_WORKER = '/sw.js';

function urlDoServiceWorker(entrada) {
  const url = new URL(String(entrada), window.location.origin);
  if (
    url.origin !== window.location.origin ||
    url.pathname !== CAMINHO_DO_SERVICE_WORKER ||
    url.search !== '' ||
    url.hash !== ''
  ) {
    throw new TypeError('URL do service worker recusada.');
  }
  return CAMINHO_DO_SERVICE_WORKER;
}

function destinoDoServiceWorker() {
  if (!window.trustedTypes) {
    return CAMINHO_DO_SERVICE_WORKER;
  }
  return trustedTypes
    .createPolicy('ponto-sw', { createScriptURL: urlDoServiceWorker })
    .createScriptURL(CAMINHO_DO_SERVICE_WORKER);
}

if ('serviceWorker' in navigator) {
  window.addEventListener('load', () => {
    navigator.serviceWorker.register(destinoDoServiceWorker()).catch(() => {});
  });
}
