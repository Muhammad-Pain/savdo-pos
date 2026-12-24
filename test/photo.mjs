import { execSync } from 'node:child_process'; import fs from 'node:fs';
const OUT = process.argv[2], sh = (c) => execSync('adb ' + c, { maxBuffer: 1e8 }), wait = (t) => new Promise(r => setTimeout(r, t)), shot = (n) => { try { fs.writeFileSync(`${OUT}/${n}.png`, sh('exec-out screencap -p')); } catch {} };
const tgt = (await (await fetch('http://127.0.0.1:9333/json')).json()).find(x => x.type === 'page'); console.log('page', tgt.url); const ws = new WebSocket(tgt.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r); let id = 0; const w = {}; ws.onmessage = m => { const d = JSON.parse(m.data); w[d.id]?.(d.result); };
const ev = (e, g) => new Promise(r => { const i = ++id; w[i] = x => r(x?.result?.value ?? x?.exceptionDetails?.text); ws.send(JSON.stringify({ id: i, method: 'Runtime.evaluate', params: { expression: e, userGesture: !!g, awaitPromise: true, returnByValue: true } })); });
console.log('ua', await ev('navigator.userAgent')); shot('0-app');
const dump = () => { try { sh('shell uiautomator dump /sdcard/u.xml'); return String(sh('shell cat /sdcard/u.xml')); } catch { return ''; } };
const tap = (xml, re) => { for (const m of xml.matchAll(/<node [^>]*>/g)) { const t = m[0], s = [t.match(/text="([^"]*)"/)?.[1], t.match(/content-desc="([^"]*)"/)?.[1]].filter(Boolean).join('|'); if (re.test(s)) { const b = t.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/).slice(1).map(Number); console.log('  tap', s.slice(0, 80)); sh(`shell input tap ${(b[0] + b[2]) >> 1} ${(b[1] + b[3]) >> 1}`); return true; } } return false; };

const until = async (f, ms = 40000) => { const t = Date.now(); let r; while (Date.now() - t < ms) { r = await f(); if (r) return r; await wait(1500); } return r; };
console.log('ver', await ev(`fetch('version.json').then(r=>r.text())`), 'native', await ev('!!window.AtlasNative'));
await ev(`(()=>{const d=document.createElement('label');d.id='lb';d.innerHTML='<input type="file" accept="image/*" multiple hidden id="tf">';document.body.append(d);window.R='';const f=document.getElementById('tf');f.oncancel=()=>{R='cancel event'};f.onchange=async()=>{const o=[];for(const x of f.files){const u=URL.createObjectURL(x),i=new Image();const l=await new Promise(r=>{i.onload=()=>r(i.naturalWidth+'x'+i.naturalHeight);i.onerror=()=>r('IMG ERR');i.src=u});o.push([x.name,x.type,x.size,l].join(' '))}R='files '+f.files.length+' '+JSON.stringify(o)}})()`);
// 1) Галерея
await ev(`document.getElementById('lb').click()`, true); console.log('sheet', await until(() => ev(`!!document.querySelector('.ph-src [data-gal]')`), 10000)); await wait(800); shot('1-sheet');
await ev(`document.querySelector('.ph-src [data-gal]').click()`, true); let x = '';
const got = await until(async () => { x = dump(); return tap(x, /Photo taken|photo\d\.jpg/i); }); console.log('picked', got); await wait(3000); shot('2-picked'); x = dump(); tap(x, /^(Add|Done|Open|Select)\b/); await until(() => ev('window.R'), 20000); console.log('GALLERY =>', await ev('window.R')); shot('3-after');
// 2) Камера
await ev(`window.R=''`); await ev(`document.getElementById('lb').click()`, true); await until(() => ev(`!!document.querySelector('.ph-src [data-cam]')`), 10000); await wait(500);
await ev(`document.querySelector('.ph-src [data-cam]').click()`, true); await wait(2500); x = dump(); shot('4-perm'); console.log('perm', tap(x, /While using the app/i));
console.log('camera ready', await until(() => ev(`!!document.querySelector('.ph-shot:not([disabled])')`), 30000)); await wait(2500); shot('5-camera'); await ev(`document.querySelector('.ph-shot')?.click()`, true); await until(() => ev('window.R'), 15000); console.log('CAMERA =>', await ev('window.R')); shot('6-end');
process.exit(0);
