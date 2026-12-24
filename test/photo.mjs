import { execSync } from 'node:child_process'; import fs from 'node:fs';
const OUT = process.argv[2], sh = (c) => execSync('adb ' + c, { maxBuffer: 1e8 }), wait = (t) => new Promise(r => setTimeout(r, t)), shot = (n) => { try { fs.writeFileSync(`${OUT}/${n}.png`, sh('exec-out screencap -p')); } catch {} };
const tgt = (await (await fetch('http://127.0.0.1:9333/json')).json()).find(x => x.type === 'page'); console.log('page', tgt.url); const ws = new WebSocket(tgt.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r); let id = 0; const w = {}; ws.onmessage = m => { const d = JSON.parse(m.data); w[d.id]?.(d.result); };
const ev = (e, g) => new Promise(r => { const i = ++id; w[i] = x => r(x?.result?.value ?? x?.exceptionDetails?.text); ws.send(JSON.stringify({ id: i, method: 'Runtime.evaluate', params: { expression: e, userGesture: !!g, awaitPromise: true, returnByValue: true } })); });
console.log('ua', await ev('navigator.userAgent')); shot('0-app');
const dump = () => { try { sh('shell uiautomator dump /sdcard/u.xml'); return String(sh('shell cat /sdcard/u.xml')); } catch { return ''; } };
const tap = (xml, re) => { for (const m of xml.matchAll(/<node [^>]*>/g)) { const t = m[0], s = [t.match(/text="([^"]*)"/)?.[1], t.match(/content-desc="([^"]*)"/)?.[1]].filter(Boolean).join('|'); if (re.test(s)) { const b = t.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/).slice(1).map(Number); console.log('  tap', s.slice(0, 80)); sh(`shell input tap ${(b[0] + b[2]) >> 1} ${(b[1] + b[3]) >> 1}`); return true; } } return false; };
for (const [k, attr] of [['multiple', 'accept="image/*" multiple'], ['single', 'accept="image/*"']]) {
  await ev(`(()=>{document.body.innerHTML='<input type=file id=f ${attr}>';window.R='nothing';const f=document.getElementById('f');f.oncancel=()=>{R='cancel event'};f.onchange=async()=>{const o=[];for(const x of f.files){const u=URL.createObjectURL(x),i=new Image();const l=await new Promise(r=>{i.onload=()=>r(i.naturalWidth+'x'+i.naturalHeight);i.onerror=()=>r('IMG ERR');i.src=u});o.push([x.name,x.type,x.size,l].join(' '))}R='files '+f.files.length+' '+JSON.stringify(o)}})()`);
  await ev(`document.getElementById('f').click()`, true); await wait(6000); shot(k + '-1'); let x = dump(); fs.writeFileSync(`${OUT}/${k}.xml`, x);
  if (!tap(x, /photo\d|Photo taken|^Photo|JPG|\.jpg/i)) console.log('  no photo node'); await wait(2500); shot(k + '-2'); x = dump(); tap(x, /^(Add|Open|Select|Done|OPEN|SELECT|ADD)\b/) ; await wait(5000); shot(k + '-3'); console.log(k, '=>', await ev('window.R'));
}
process.exit(0);
