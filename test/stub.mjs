// Сервери сохта барои санҷиш: ҳолат аз файли /tmp/mode (pin | lock | open | end:СОНИЯ | err)
import http from 'node:http'; import fs from 'node:fs';
const L = JSON.parse(fs.readFileSync(new URL('./lock.json', import.meta.url))); let ends = 0, was = '';
http.createServer((q, r) => { let b = ''; q.on('data', d => b += d); q.on('end', () => {
  const m = fs.existsSync('/tmp/mode') ? fs.readFileSync('/tmp/mode', 'utf8').trim() : 'lock', o = { ...L, now: new Date().toISOString() };
  if (m !== was) { console.log(m, b.slice(0, 200)); was = m; if (m === 'open') ends = Date.now() + 3600e3; if (m.startsWith('end:')) ends = Date.now() + 1000 * +m.slice(4); }
  if (m === 'err') { r.statusCode = 500; return r.end('{}'); }
  r.setHeader('content-type', 'application/json');
  if (m === 'pin') return r.end(JSON.stringify({ paired: false, pin: '482913', now: o.now }));
  if (m !== 'lock' && Date.now() < ends) { o.pending = null; o.open = true; o.session = { id: 5, mode: 'timed', status: 'active', started_at: o.now, run_from: o.now, ends_at: new Date(ends).toISOString(), acc_sec: 0, amount: 15 }; }
  r.end(JSON.stringify(o)); }); }).listen(8099, '0.0.0.0');
