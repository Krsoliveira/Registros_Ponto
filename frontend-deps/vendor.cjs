const fs = require('node:fs');
const path = require('node:path');
const pacote = require('./node_modules/dompurify/package.json');
const destino = path.resolve(__dirname, '../src/main/resources/static/vendor', 'dompurify-' + pacote.version);
const verificar = process.argv.includes('--check');
if (!verificar) fs.mkdirSync(destino, { recursive: true });
for (const [origem, nome] of [['dist/purify.min.js', 'purify.min.js'], ['LICENSE', 'LICENSE']]) {
  const fonte = path.join(__dirname, 'node_modules/dompurify', origem);
  const arquivo = path.join(destino, nome);
  if (verificar) {
    if (!fs.existsSync(arquivo) || !fs.readFileSync(fonte).equals(fs.readFileSync(arquivo))) {
      throw new Error('Arquivo de terceiro divergente. Execute npm run vendor: ' + nome);
    }
  } else {
    fs.copyFileSync(fonte, arquivo);
  }
}
