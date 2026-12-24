import { execSync } from 'node:child_process'; import fs from 'node:fs';
const OUT = process.argv[2], sh = (c) => execSync('adb ' + c, { maxBuffer: 1e8 }), wait = (t) => new Promise(r => setTimeout(r, t)), shot = (n) => { try { fs.writeFileSync(`${OUT}/${n}.png`, sh('exec-out screencap -p')); } catch {} };
const tgt = (await (await fetch('http://127.0.0.1:9333/json')).json()).find(x => x.type === 'page'); console.log('page', tgt.url); const ws = new WebSocket(tgt.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r); let id = 0; const w = {}; ws.onmessage = m => { const d = JSON.parse(m.data); w[d.id]?.(d.result); };
const ev = (e, g) => new Promise(r => { const i = ++id; w[i] = x => r(x?.result?.value ?? x?.exceptionDetails?.text); ws.send(JSON.stringify({ id: i, method: 'Runtime.evaluate', params: { expression: e, userGesture: !!g, awaitPromise: true, returnByValue: true } })); });
console.log('ua', await ev('navigator.userAgent')); shot(process.argv[3]+'-app');
const dump = () => { try { sh('shell uiautomator dump /sdcard/u.xml'); return String(sh('shell cat /sdcard/u.xml')); } catch { return ''; } };
const tap = (xml, re) => { for (const m of xml.matchAll(/<node [^>]*>/g)) { const t = m[0], s = [t.match(/text="([^"]*)"/)?.[1], t.match(/content-desc="([^"]*)"/)?.[1]].filter(Boolean).join('|'); if (re.test(s)) { const b = t.match(/bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"/).slice(1).map(Number); console.log('  tap', s.slice(0, 80)); sh(`shell input tap ${(b[0] + b[2]) >> 1} ${(b[1] + b[3]) >> 1}`); return true; } } return false; };

const until = async (f, ms = 40000) => { const t = Date.now(); let r; while (Date.now() - t < ms) { r = await f(); if (r) return r; await wait(1500); } return r; };
console.log('ver', await ev(`fetch('version.json').then(r=>r.text())`), 'native', await ev('!!window.AtlasNative'));

await ev(`(()=>{const d=document.createElement('label');d.id='lb';d.innerHTML='<input type="file" accept="image/*" multiple hidden id="tf">';document.body.append(d);window.R='';const f=document.getElementById('tf');
const im=(b)=>{const u=URL.createObjectURL(b),i=new Image();return new Promise(r=>{i.onload=()=>r('OK '+i.naturalWidth+'x'+i.naturalHeight);i.onerror=()=>r('IMG ERR');i.src=u})};
const T=async(n,g)=>{let r;try{r=await Promise.race([g(),new Promise(r=>setTimeout(()=>r('TIMEOUT'),6000))])}catch(e){r='ERR '+e.name+': '+e.message}return n+' -> '+r};
f.oncancel=()=>{R='cancel event'};f.onchange=async()=>{const x=f.files[0],o=[x.name,x.type,x.size,'mod '+x.lastModified+' now '+Date.now()];
o.push(await T('img blob url',()=>im(x)));o.push(await T('arrayBuffer',async()=>{const a=new Uint8Array(await x.arrayBuffer());return a.length+' first '+[...a.slice(0,4)]}));
o.push(await T('buffer->blob->img',async()=>im(new Blob([await x.arrayBuffer()],{type:'image/jpeg'}))));o.push(await T('reader',()=>new Promise((r,j)=>{const q=new FileReader();q.onload=()=>r(q.result.length);q.onerror=()=>j(q.error);q.readAsDataURL(x)})));
o.push(await T('slice',async()=>(await x.slice(0,100).arrayBuffer()).byteLength));o.push(await T('fetch blob',async()=>{const q=await fetch(URL.createObjectURL(x));return q.status+' '+(await q.arrayBuffer()).byteLength}));o.push(await T('bitmap',async()=>{const b=await createImageBitmap(x);return b.width+'x'+b.height}));o.push(await T('img again',()=>im(x)));R=o.join('\\n   ')}})()`);
const st0 = () => { try { return String(sh('shell ls -la --time-style=full-iso /sdcard/Pictures/')) + sh('shell date'); } catch (e) { return ''; } }; 
await ev(`document.getElementById('lb').click()`, true); console.log('sheet', await until(() => ev(`!!document.querySelector('.ph-src [data-gal]')`), 10000)); await wait(800);
await ev(`document.querySelector('.ph-src [data-gal]').click()`, true); let x = '';
const got = await until(async () => { x = dump(); return tap(x, /Photo taken|photo\d\.jpg/i); }); console.log('picked', got); await wait(3000); x = dump(); tap(x, /^(Add|Done|Open|Select)\b/); await until(() => ev('window.R'), 60000); console.log('GALLERY =>', await ev('window.R')); shot(process.argv[3]+'-after');
process.exit(0);
