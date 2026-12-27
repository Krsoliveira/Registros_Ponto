const http = require('node:http');
const fs = require('node:fs');
const path = require('node:path');

const raiz = path.resolve(__dirname, '../src/main/resources/static');
const tipos = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'text/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.woff2': 'font/woff2',
  '.webmanifest': 'application/manifest+json',
};
// Espelha a política da aplicação para testar o comportamento do navegador.
const cspBase = "default-src 'self'; script-src 'self'; style-src 'self'; img-src 'self' data:; "
  + "font-src 'self'; connect-src 'self'; object-src 'none'; base-uri 'self'; "
  + "form-action 'self'; frame-ancestors 'none'";

http.createServer((req, res) => {
  const trustedTypes = "require-trusted-types-for 'script'; trusted-types dompurify ponto-sw";
  const modo = process.env.TESTAR_TRUSTED_TYPES;
  res.setHeader('Content-Security-Policy', modo === 'report' ? cspBase : cspBase + '; ' + trustedTypes);
  if (modo === 'report') {
    res.setHeader('Content-Security-Policy-Report-Only', trustedTypes);
  }
  res.setHeader('X-Content-Type-Options', 'nosniff');
  let nome;
  try {
    nome = decodeURIComponent(new URL(req.url, 'http://localhost').pathname);
  } catch {
    res.writeHead(400).end();
    return;
  }
  if (nome === '/') nome = '/index.html';
  const arquivo = path.resolve(raiz, '.' + nome);
  if (!arquivo.startsWith(raiz + path.sep)) {
    res.writeHead(403).end();
    return;
  }
  fs.readFile(arquivo, (erro, dados) => {
    if (erro) {
      res.writeHead(404).end();
      return;
    }
    res.setHeader('Content-Type', tipos[path.extname(arquivo)] || 'application/octet-stream');
    res.end(dados);
  });
}).listen(4173, '127.0.0.1');
