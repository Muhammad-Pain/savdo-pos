// Сохтани сайт дар Vercel: бастаро аз GitHub (коммити муайян) мегирад, sha256-ро месанҷад ва мекушояд
const z = require('zlib'), f = require('fs'), p = require('path'), https = require('https'), crypto = require('crypto');
const URL = 'https://raw.githubusercontent.com/Muhammad-Pain/savdo-pos/7e12ce7c3428973ca8ba2d4119242023b78f169f/site.br';
const SUM = 'cc63a392a17d87e6cf9219445b6eb19bbbfc083c569b8dc886bf9ea5732d3c24';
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
