"""Where every shop of the price data is: python3 tools/kedai.py OUT [OLD.json]   -> kedai.json {premise code: [lat, lon, how]}
how 3 = the shop itself on OpenStreetMap, 2 = its street or area, 1 = only the middle of its postcode. (c) OpenStreetMap contributors, ODbL; postcodes GeoNames, CC BY 4.0.
Each address is asked once and kept, one question a second, as Nominatim's rules ask."""
import sys, os, re, io, json, math, time, zipfile, urllib.request, urllib.parse, datetime as D
import pandas as pd
V = 3      # raise it when the matching below changes: old answers are then checked again
out = sys.argv[1]; os.makedirs(out, exist_ok=True); old = json.load(open(sys.argv[2])) if len(sys.argv) > 2 and os.path.exists(sys.argv[2]) else {}
redo = old.get('_v') != V
UA = {'User-Agent': 'ProMyDay/1.0 (github.com/alemmaxx/ProMyDay; shop price app)'}; SRC = 'https://storage.data.gov.my/pricecatcher/'; T0 = time.time()
def get(u, data=None, t=60): return urllib.request.urlopen(urllib.request.Request(u, data=data, headers=UA), timeout=t).read()
def km(a, b): p = math.pi / 180; x = (b[1] - a[1]) * p * math.cos((a[0] + b[0]) / 2 * p); y = (b[0] - a[0]) * p; return 6371 * math.hypot(x, y)
shop = pd.read_parquet(SRC + 'lookup_premise.parquet').dropna(subset=['premise', 'district', 'state']); shop = shop[shop.premise_type.str.contains('Mini|Raya|Runcit|Basah|Hyper|Serbaneka|Borong', regex=True)]
now = D.date.today(); act = set()
for m in (now.replace(day=1), now.replace(day=1) - D.timedelta(days=1)):
    try: act |= set(pd.read_parquet(f'{SRC}pricecatcher_{m:%Y-%m}.parquet', columns=['premise_code']).premise_code)
    except Exception as e: print('no month', m, type(e).__name__)
shop = shop[shop.premise_code.isin(act)]; print('shops', len(shop), 'known', len(old))
PC = {}
for l in zipfile.ZipFile(io.BytesIO(get('https://download.geonames.org/export/zip/MY.zip'))).read('MY.txt').decode().splitlines():
    f = l.split('\t'); PC.setdefault(f[1], []).append((float(f[9]), float(f[10])))
PC = {k: (sum(a for a, _ in v) / len(v), sum(b for _, b in v) / len(v)) for k, v in PC.items()}; print('postcodes', len(PC))
Q = '[out:json][timeout:240];area["ISO3166-1"="MY"][admin_level=2]->.m;(nwr["shop"~"supermarket|convenience|hypermarket|grocery|general|wholesale|department_store|greengrocer|mall"]["name"](area.m);nwr["amenity"="marketplace"]["name"](area.m););out center tags;'
HOSTS = ('https://overpass-api.de/api/interpreter', 'https://overpass.kumi.systems/api/interpreter', 'https://overpass.private.coffee/api/interpreter')
def over(q):
    for i in range(2):
        for h in HOSTS:
            try: return get(h, urllib.parse.urlencode({'data': q}).encode(), 300).decode()
            except Exception as x: print('overpass', h, type(x).__name__, x); time.sleep(10)
    return ''
O = []
for e in json.loads(over(Q) or '{"elements":[]}')['elements']: c = e.get('center') or e; O.append(((c['lat'], c['lon']), e['tags']))
print('map shops', len(O))
# the free postcode list is wrong in places (47100 Puchong by 15 km): where the map knows enough addresses with that postcode, their middle is used
AD = {}
for l in over('[out:csv(::lat,::lon,"addr:postcode";false;"|")][timeout:280];area["ISO3166-1"="MY"][admin_level=2]->.m;nwr["addr:postcode"](area.m);out center;').splitlines():
    f = l.split('|')
    if len(f) == 3 and re.fullmatch(r'\d{5}', f[2]) and f[0]: AD.setdefault(f[2], []).append((float(f[0]), float(f[1])))
fix = 0
for k, v in AD.items():
    if len(v) < 4: continue
    c = (sorted(a for a, _ in v)[len(v) // 2], sorted(b for _, b in v)[len(v) // 2])
    if k in PC and km(PC[k], c) > 3: fix += 1
    PC[k] = c
print('postcodes on the map', len(AD), 'moved more than 3 km', fix, '47100', PC.get('47100'))
STOP = set('sdn bhd m the of dan jalan jln taman tmn no lot kedai pasaraya pasar raya mini market mart supermarket hypermarket store enterprise trading runcit cash carry besar basah awam am borong berhad kampung kg bandar sri seri'.split())
ALIAS = [(r'\b99\s*speed\s*mart\b', '99speedmart'), (r"\btesco( extra)?\b|\blotus'?s?\b", 'lotus'), (r'\bk\s*k\s*(super)?\s*mart\b', 'kkmart'), (r'\baeon\s*big\b', 'aeonbig'), (r'\bmr\.?\s*diy\b', 'mrdiy'), (r'\bseksyen\b|\bsection\b', 'sek')]
def tok(s):
    s = str(s).lower()
    for a, b in ALIAS: s = re.sub(a, b, s)
    return [w for w in re.split(r'[^a-z0-9]+', s) if w and (len(w) > 1 or w.isdigit())]
OT = [(p, set(tok(t['name'] + ' ' + t.get('branch', ''))), set(tok(' '.join(t.get(k, '') for k in ('addr:street', 'addr:suburb', 'addr:city', 'addr:place'))))) for p, t in O]
DF = {}
for _, t, a in OT:
    for w in t | a: DF[w] = DF.get(w, 0) + 1
wt = lambda w: 0 if w in STOP or w == 'sek' else 1 if DF.get(w, 0) < 90 else .15      # a place name that is everywhere says little
BOX = (0.8, 99.5, 7.5, 119.4)
def ask(q):
    time.sleep(1.1)
    try: r = json.loads(get('https://nominatim.openstreetmap.org/search?' + urllib.parse.urlencode({'q': q, 'format': 'jsonv2', 'limit': 3, 'countrycodes': 'my'}), t=30))
    except Exception as e: print('ask', type(e).__name__); time.sleep(5); return []
    return [((float(x['lat']), float(x['lon'])), x.get('category', '') + '/' + x.get('type', ''), x.get('place_rank', 0)) for x in r]
R = {}; n = {1: 0, 2: 0, 3: 0, 0: 0}; asked = 0; later = 0; FAR = {}; USED = set()
shop['first'] = [0 if re.search('Selangor|Kuala|Putra', s) else 1 for s in shop.state]
for r in shop.sort_values(['first', 'premise_code']).itertuples():
    k = str(r.premise_code); ad = re.sub(r'[\r\n]+', ' ', str(r.address or '')); pc = re.findall(r'\b(\d{5})\b', ad); mid = next((PC[p] for p in reversed(pc) if p in PC), None)
    if not redo and k in old and old[k][2] >= 2: R[k] = old[k]; USED.add(tuple(old[k][:2])); n[old[k][2]] += 1; continue
    name = tok(r.premise); core = [w for w in name if w not in STOP]; where = set(tok(ad)) | set(name); best = None
    chain = bool(core) and core[0] in ('99speedmart', 'lotus', 'kkmart', 'giant', 'econsave', 'mydin', 'aeonbig', 'aeon', 'segi', 'hero', 'tf', 'nsk', 'speedmart')
    if core and mid:
        for p, t, a in OT:
            if core[0] not in t: continue
            d = km(p, mid)
            if d > 9 or (chain and (round(p[0], 4), round(p[1], 4)) in USED): continue      # one point is one branch
            nm = {w for w in core[1:] if w.isdigit()}
            if nm and not nm <= (t | a): continue      # Seksyen 2 is not Seksyen 7
            hit = sum(wt(w) for w in ((t | a) & where) - {core[0]}); full = all(w in t for w in core)
            if chain and hit < .9: continue            # one of many branches: something besides the brand and the town must agree
            sc = hit * 1.5 - d / 6 + (2 if full else 0)
            if best is None or sc > best[0]: best = (sc, p, d)
    if best and best[0] >= 1.2: R[k] = [round(best[1][0], 4), round(best[1][1], 4), 3]; USED.add(tuple(R[k][:2])); n[3] += 1; continue
    got = None; o = old.get(k)
    if redo and o and (o[2] == 2 and mid and km(o, mid) < 6 or o[2] == 3 and not chain): R[k] = o; n[o[2]] += 1; continue
    if redo and o and o[2] >= 2 and mid: R[k] = [round(mid[0], 4), round(mid[1], 4), 1, int(time.time())]; n[1] += 1; continue
    tried = k in old and len(old[k]) > 3 and old[k][3] > time.time() - 60 * 86400
    if not tried and time.time() - T0 > 1200: later += 1; tried = None
    if tried is False:
        asked += 1; dist = '' if 'W.P' in r.state else r.district; st = r.state.replace('W.P. ', '')
        parts = [x.strip() for x in ad.split(',') if x.strip()]; street = next((x for x in parts if re.search(r'(?i)\b(jalan|jln|lorong|lrg|persiaran|lebuh)\b', x)), ''); street = re.sub(r'(?i)^.*?\b(?=(jalan|jln|lorong|lrg|persiaran|lebuh)\b)', '', street); street = re.sub(r'(?i)\bjln\b\.?', 'Jalan', street); street = re.sub(r'\b\d{5}\b.*', '', street).strip()
        area = next((re.sub(r'\b\d{5}\b.*', '', x).strip() for x in parts if re.search(r'(?i)\b(taman|tmn|kampung|kg|bandar|seksyen|desa|pekan)\b', x)), '')
        for q, lv in ((f'{r.premise}, {dist}, {st}', 3), (f'{street}, {pc[-1] if pc else dist}, {st}' if street else '', 2), (f'{area}, {dist}, {st}' if area else '', 2)):
            if not q: continue
            for p, ty, rk in ask(q):
                if BOX[0] < p[0] < BOX[2] and BOX[1] < p[1] < BOX[3] and (km(p, mid) < (8 if lv == 3 else 6) if mid else True) and (tuple(round(z, 4) for z in p) not in USED if chain else True) and rk >= 16: got = [round(p[0], 4), round(p[1], 4), 3 if lv == 3 and re.match('shop|amenity|building', ty) else 2]; break
            if got: break
    if got: R[k] = got
    else:
        w = int(old[k][3]) if tried else 0 if tried is None else int(time.time())
        if mid: R[k] = [round(mid[0], 4), round(mid[1], 4), 1, w]
        else: FAR[k] = (r.state + r.district, w)
    n[got[2] if got else 1 if mid else 0] += 1
    if asked % 100 == 0 and asked: print(asked, 'asked', n, int(time.time() - T0), 's', flush=True)
# no postcode in the address: the middle of its district's other shops
by = {}; S9 = {str(x.premise_code): x.state + x.district for x in shop.itertuples()}
for k, v in R.items(): by.setdefault(S9[k], []).append(v)
mdl = {k: (sorted(x[0] for x in v)[len(v) // 2], sorted(x[1] for x in v)[len(v) // 2]) for k, v in by.items()}
for k, v in list(R.items()):
    if v[2] == 2 and km(v, mdl[S9[k]]) > 70: R[k] = [*mdl[S9[k]], 1, int(time.time())]
for k, (g, w) in FAR.items():
    if g in mdl: R[k] = [*mdl[g], 1, w]
open(out + '/later', 'w').write(str(later)); print('left for the next round', later)
R['_v'] = V
json.dump(R, open(out + '/kedai.json', 'w'), separators=(',', ':')); print('done', len(R) - 1, 'of', len(shop), 'by kind', n, 'asked', asked)
for c in list(shop.sample(min(25, len(shop)), random_state=3).itertuples()): print(c.premise, '|', c.address, '|', R.get(str(c.premise_code)))
for x in shop.itertuples():
    if re.search(r'(?i)puchong|99 ?speed', f'{x.premise} {x.address}') and 'Selangor' in x.state: print('*', x.premise, '|', str(x.address)[:90], '|', R.get(str(x.premise_code)))
if len(R) < len(shop) * .5: sys.exit('too little')
