const { parse } = require('acorn');
const fs = require('node:fs');
const path = require('node:path');
const { createHash } = require('node:crypto');

const pasta = path.resolve(__dirname, '../../main/resources/static/js');

function literalSeguro(no) {
  if (no.type === 'Literal') return true;
  if (no.type === 'ConditionalExpression') {
    return literalSeguro(no.consequent) && literalSeguro(no.alternate);
  }
  return false;
}

function escapado(no) {
  return no.type === 'CallExpression'
    && no.callee.type === 'Identifier'
    && no.callee.name === 'escapeHtml'
    && no.arguments.length === 1;
}

function analisar(fonte) {
  const arvore = parse(fonte, { ecmaVersion: 'latest', sourceType: 'script' });
  const achados = [];
  function visitar(no) {
    if (!no || typeof no !== 'object') return;
    if (no.type === 'TemplateLiteral'
        && no.quasis.some(parte => /<[a-zA-Z/]/.test(parte.value.raw))) {
      // Mudanças no HTML ao redor exigem nova revisão da exceção existente.
      const contexto = createHash('sha256')
        .update(JSON.stringify(no.quasis.map(parte => parte.value.raw)))
        .digest('hex').slice(0, 16);
      for (const expressao of no.expressions) {
        if (!escapado(expressao) && !literalSeguro(expressao)) {
          achados.push([fonte.slice(expressao.start, expressao.end), contexto]);
        }
      }
    }
    for (const valor of Object.values(no)) {
      if (Array.isArray(valor)) valor.forEach(visitar);
      else if (valor && typeof valor === 'object') visitar(valor);
    }
  }
  visitar(arvore);
  return achados;
}

function inventario() {
  const resultado = [];
  function scripts(diretorio) {
    return fs.readdirSync(path.join(pasta, diretorio), { withFileTypes: true }).flatMap(entrada => {
      const relativo = path.join(diretorio, entrada.name);
      if (entrada.isDirectory()) return scripts(relativo);
      return entrada.isFile() && entrada.name.endsWith('.js') ? [relativo] : [];
    });
  }
  for (const arquivo of scripts('').sort()) {
    const fonte = fs.readFileSync(path.join(pasta, arquivo), 'utf8');
    for (const [expressao, contexto] of analisar(fonte)) {
      resultado.push([arquivo.split(path.sep).join('/'), expressao, contexto]);
    }
  }
  return resultado.sort((a, b) => {
    const primeiro = JSON.stringify(a);
    const segundo = JSON.stringify(b);
    return primeiro < segundo ? -1 : primeiro > segundo ? 1 : 0;
  });
}

module.exports = { analisar, inventario };
