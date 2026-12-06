// Сохтани сайт дар Vercel: бастаро аз GitHub (коммити муайян) мегирад, sha256-ро месанҷад ва мекушояд
const z = require('zlib'), f = require('fs'), p = require('path'), https = require('https'), crypto = require('crypto');
const URL = 'https://raw.githubusercontent.com/Muhammad-Pain/savdo-pos/4d780b3d7916658a80b9f74774c1d3d4919ca368/site.br';
const SUM = '7b4d59dbb2249398a87de86add90e35444ec197130d68bf1e7241fcd230cdd5d';
const get = (u, n = 0) => new Promise((ok, bad) => https.get(u, r => {
  if (r.statusCode >= 300 && r.statusCode < 400 && r.headers.location && n < 5) return ok(get(r.headers.location, n + 1));
  if (r.statusCode !== 200) return bad(new Error('HTTP ' + r.statusCode));
  const c = []; r.on('data', d => c.push(d)); r.on('end', () => ok(Buffer.concat(c)));
}).on('error', bad));
(async () => {
  const b = await get(URL);
  const h = crypto.createHash('sha256').update(b).digest('hex');
  if (h !== SUM) throw new Error('checksum mismatch ' + h);
  const j = JSON.parse(z.brotliDecompressSync(b).toString('utf8'));
  for (const [k, v] of Object.entries(j)) { const d = p.join('public', k); f.mkdirSync(p.dirname(d), { recursive: true }); f.writeFileSync(d, typeof v === 'string' ? v : Buffer.from(v.b64, 'base64')); }
  console.log('Atlas files:', Object.keys(j).length);
})().catch(e => { console.error(e); process.exit(1); });
