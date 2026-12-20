const fs = require('fs');
const t = fs.readFileSync('src/renderer/js/i18n.js', 'utf8');
function keys(section) {
  const m = {};
  const re = /"([a-z0-9_.]+)":\s*"/g;
  let x;
  while ((x = re.exec(section))) m[x[1]] = 1;
  return m;
}
const deIdx = t.indexOf('de:');
const enIdx = t.indexOf('en:');
const de = keys(t.slice(deIdx, enIdx));
const en = keys(t.slice(enIdx));
const missing = Object.keys(de).filter(k => !en[k]);
console.log('fehlend in EN (' + missing.length + '):');
console.log(missing.join('\n'));
const used = new Set();
for (const f of fs.readdirSync('src/renderer/js')) {
  const c = fs.readFileSync('src/renderer/js/' + f, 'utf8');
  let x;
  const re = /I18n\.t\("([a-z0-9_.]+)"\)/g;
  while ((x = re.exec(c))) used.add(x[1]);
}
const missUsed = [...used].filter(k => !de[k]);
console.log('benutzt aber nicht in DE (' + missUsed.length + '):');
console.log(missUsed.join('\n'));
