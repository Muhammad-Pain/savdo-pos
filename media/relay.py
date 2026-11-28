# jobs.json: [{"name": "pizza-base", "url": "https://…", "cut": true}]
import json, sys, os, io, requests
from PIL import Image
jobs = json.load(open(sys.argv[1])); out = sys.argv[2]; os.makedirs(out, exist_ok=True)
session = None
log = []
for j in jobs:
    name = j['name']
    try:
        r = None
        for u in j.get('urls') or [j['url']]:
            try:
                r = requests.get(u, timeout=120, headers={'User-Agent': 'Mozilla/5.0'})
                r.raise_for_status(); break
            except Exception as e:
                last = e; r = None
        if r is None: raise last
        im = Image.open(io.BytesIO(r.content)).convert('RGB')
        im.save(f'{out}/{name}.jpg', quality=92)
        if j.get('cut'):
            from rembg import remove, new_session
            if session is None: session = new_session(j.get('model', 'isnet-general-use'))
            cut = remove(im, session=session, alpha_matting=bool(j.get('matting', False)))
            cut.save(f'{out}/{name}.png')
        log.append({'name': name, 'ok': True, 'size': im.size})
    except Exception as e:
        log.append({'name': name, 'ok': False, 'error': str(e)[:300]})
prev = []
json.dump(log, open(f'{out}/_last.json', 'w'), indent=1)
print(json.dumps(log, indent=1))
