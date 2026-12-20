const c = require('fs').readFileSync('src/renderer/js/blocks.js', 'utf8');
const msgs = [...c.matchAll(/B\("([^"]+)",\s*[A-Z_0-9]+,\s*"([^"]+)"/g)].map(m => m[1] + ' = ' + m[2]);
console.log(msgs.join('\n'));
