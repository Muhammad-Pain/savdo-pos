// Edge-ро бо парчамҳои барнома мекушоем ва аз саҳифаи ҳақиқии https ба «ёвар» муроҷиат мекунем
import { spawn } from 'node:child_process'; import fs from 'node:fs'; import os from 'node:os'; import path from 'node:path';
const exe = ['C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe', 'C:/Program Files/Microsoft/Edge/Application/msedge.exe'].find(f => fs.existsSync(f)); if (!exe) { console.log('skip: no Edge'); process.exit(0); }
const src = fs.readFileSync('windows/Program.cs', 'utf8'), flags = [...src.matchAll(/^\s+"(--[^"=]+(?:=[^"]*)?)",$/gm)].map(m => m[1]).filter(f => !f.startsWith('--app')); console.log(flags.join('\n'));
const run = async (fl, site) => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'edge-')), port = 9300 + Math.floor(Math.random() * 500);
  const p = spawn(exe, [...fl, '--headless=new', `--remote-debugging-port=${port}`, `--user-data-dir=${dir}`, site], { stdio: 'ignore' });
  try {
    let t; for (let i = 0; i < 40 && !t; i++) { await new Promise(r => setTimeout(r, 500)); t = await fetch(`http://127.0.0.1:${port}/json`).then(r => r.json()).then(l => l.find(x => x.type === 'page' && x.url.startsWith('https://'))).catch(() => null); }
    const ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r); let id = 0; const wait = {}; ws.onmessage = e => { const m = JSON.parse(e.data); wait[m.id]?.(m.result); };
    const cmd = (method, params = {}) => new Promise(r => { wait[++id] = r; ws.send(JSON.stringify({ id, method, params })); });
    if (process.env.BYPASS_CSP) { await cmd('Page.enable'); await cmd('Page.setBypassCSP', { enabled: true }); await cmd('Page.reload'); await new Promise(r => setTimeout(r, 4000)); }
    const ex = `(async()=>{const r=await Promise.race([fetch('http://127.0.0.1:47611/v1/info').then(r=>r.json()).then(j=>'info '+j.ver+' '+j.printers.length),new Promise(r=>setTimeout(()=>r('timeout'),6000))]).catch(e=>'ERR '+e.message);const w=await Promise.race([fetch('http://127.0.0.1:47611/v1/raw?printer=Receipt%20POS-58',{method:'POST',headers:{'Content-Type':'application/octet-stream'},body:new Uint8Array([27,64,65])}).then(r=>r.text()),new Promise(r=>setTimeout(()=>r('timeout'),6000))]).catch(e=>'ERR '+e.message);return r+' | '+w})()`;
    const v = await cmd('Browser.getVersion'); const r = await cmd('Runtime.evaluate', { expression: ex, awaitPromise: true, returnByValue: true }); ws.close(); return v.product + ' → ' + r.result.value;
  } finally { p.kill(); }
};
const a = await run(flags, 'https://atlas-kassa.vercel.app/version.json'); console.log('with app flags:', a);
console.log('plain browser :', await run([], 'https://atlas-kassa.vercel.app/version.json'));
if (!/info 2\.0/.test(a) || !/"ok":true/.test(a)) { console.log('FAIL browser → helper'); process.exit(1); } console.log('ok   browser → helper'); process.exit(0);
