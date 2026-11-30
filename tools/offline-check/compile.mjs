import fs from 'node:fs';
import path from 'node:path';
const origFetch = globalThis.fetch;
globalThis.fetch = async (url) => {
  const u = String(url);
  if (u.startsWith('file://') || u.startsWith('/')) {
    const p = u.replace('file://','');
    if (!fs.existsSync(p)) return new Response('', {status: 404});
    return new Response(fs.readFileSync(p), {headers: {'content-type': u.endsWith('.wasm') ? 'application/wasm' : 'application/octet-stream'}});
  }
  return origFetch(url);
};
const { load } = await import('./package/compiler.wasm-runtime.js');
const teavm = await load(new Int8Array(fs.readFileSync(new URL('./package/compiler.wasm', import.meta.url))));
const compiler = teavm.exports.createCompiler();
compiler.setSdk(new Int8Array(fs.readFileSync(process.env.SDK_JAR || '/tmp/libs/jdk21-sdk-origmi.bin')));
for (const j of (process.env.EXTRA_CLASSPATH_JARS || '').split(',').filter(Boolean)) compiler.addJarFile(new Int8Array(fs.readFileSync(j)));
const out = process.argv[2];
let errors = 0;
compiler.onDiagnostic(d => {
  let sev = '', msg = '', file = '', line = 0;
  try { sev = String(d.severity); msg = String(d.message); file = String(d.fileName); line = d.lineNumber; } catch (e) {}
  if (sev.toLowerCase().includes('error')) { errors++; console.error(`ERROR ${file}:${line}: ${msg}`); }
});
function walk(dir) {
  for (const e of fs.readdirSync(dir, {withFileTypes: true})) {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) walk(p);
    else if (e.name.endsWith('.java') && e.name !== 'module-info.java' && e.name !== 'package-info.java')
      compiler.addSourceFile(e.name, fs.readFileSync(p, 'utf8'));
  }
}
for (const r of process.argv.slice(3)) walk(r);
try { compiler.compile(); } catch (e) { console.error('COMPILE CRASH', e.message); process.exit(2); }
console.log('compile errors:', errors);
if (errors === 0 && out) { const jar = compiler.getOutputJar(); fs.writeFileSync(out, Buffer.from(jar)); console.log('wrote', out, jar.length, 'bytes'); }
process.exit(errors === 0 ? 0 : 1);
