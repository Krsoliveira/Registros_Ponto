const { test } = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const { parse } = require('acorn');
const { analisar, inventario } = require('./html-seguro.cjs');

test('detecta campos desconhecidos e interpolações em várias linhas', () => {
  const fonte = 'const html = `<p>\n${novo.campo}\n</p>`;';
  assert.deepEqual(analisar(fonte).map(([expressao]) => expressao), ['novo.campo']);
});

test('escape parcial ou combinado com texto cru continua sendo detectado', () => {
  const fonte = 'const html = `<p>${escapeHtml(nome)} ${escapeHtml(nome) + outro} '
    + '${condicao ? escapeHtml(nome) : outro}</p>`;';
  assert.deepEqual(analisar(fonte).map(([expressao]) => expressao), [
    'escapeHtml(nome) + outro',
    'condicao ? escapeHtml(nome) : outro',
  ]);
});

test('analisa templates HTML aninhados e ignora comentários e texto literal', () => {
  const fonte = '// `<p>${ignorado}</p>`\n'
    + 'const texto = "`<p>${ignorado}</p>`"; '
    + 'const html = `<div>${condicao ? `<b>${novo.valor}</b>` : ""}</div>`;';
  const encontrados = analisar(fonte).map(([expressao]) => expressao);
  assert.ok(encontrados.includes('novo.valor'));
  assert.ok(!encontrados.includes('ignorado'));
});

test('templates HTML não ganham interpolações sem revisão', () => {
  const arquivo = path.join(__dirname, 'html-interpolacoes-legadas.json');
  const legadas = JSON.parse(fs.readFileSync(arquivo, 'utf8'));
  assert.deepEqual(inventario(), legadas,
    'Revise o escape dos novos valores. Remova também exceções que deixaram de existir.');
});

test('escapeHtml neutraliza caracteres de texto e atributos', () => {
  const arquivo = path.resolve(__dirname, '../../main/resources/static/js/dashboard.js');
  const fonte = fs.readFileSync(arquivo, 'utf8');
  const arvore = parse(fonte, { ecmaVersion: 'latest' });
  const funcao = arvore.body.find(no => no.type === 'FunctionDeclaration'
    && no.id.name === 'escapeHtml');
  assert.ok(funcao);
  const escapar = vm.runInNewContext('(' + fonte.slice(funcao.start, funcao.end) + ')');
  assert.equal(escapar('<img src=x onerror="alert(1)"> & \''),
    '&lt;img src=x onerror=&quot;alert(1)&quot;&gt; &amp; &#39;');
  assert.equal(escapar(null), '');
});
