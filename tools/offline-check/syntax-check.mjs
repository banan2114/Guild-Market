import fs from 'node:fs';
import path from 'node:path';
const { load } = await import('./package/compiler.wasm-runtime.js');
const teavm = await load(new Int8Array(fs.readFileSync(new URL('./package/compiler.wasm', import.meta.url))));
const compiler = teavm.exports.createCompiler();
compiler.setSdk(new Int8Array(fs.readFileSync('/tmp/libs/jdk21-sdk-origmi.bin')));
for (const j of ['/tmp/libs/jdk21-extra.jar','/tmp/libs/gson.jar','/tmp/libs/mod-main.jar']) compiler.addJarFile(new Int8Array(fs.readFileSync(j)));
let syntax = 0, symbol = 0; const other = [];
compiler.onDiagnostic(d => {
  let sev='', msg='', file='';
  try { sev=String(d.severity); msg=String(d.message); file=String(d.fileName); } catch(e) {}
  if (!sev.toLowerCase().includes('error')) return;
  if (/cannot find symbol|does not exist|package .* does not|static import only/.test(msg)) { symbol++; return; }
  syntax++; other.push(`${file}: ${msg.slice(0,140)}`);
});
function walk(dir){for(const e of fs.readdirSync(dir,{withFileTypes:true})){const p=path.join(dir,e.name);if(e.isDirectory())walk(p);else if(e.name.endsWith('.java'))compiler.addSourceFile(e.name,fs.readFileSync(p,'utf8'));}}
walk(process.argv[2]);
try { compiler.compile(); } catch(e) { console.log('CRASH', e.message); }
console.log('symbol errors (expected, Minecraft absent):', symbol, '| NON-symbol errors:', syntax);
for (const o of other.slice(0,15)) console.log('  ', o);
