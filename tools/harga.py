"""Shop prices (PriceCatcher, KPDN and DOSM, data.gov.my, CC BY 4.0) -> small files for the app, one per district: python3 tools/harga.py OUT
barang.json {d, i:[[code, name, unit, group, size, kind g|ml|n|p, usual price, 1 if sold loose by weight]]}
daerah.json {d, l:[[key, name, state, shops]], m:{weather district: key}}      <key>.json {d, k:[[shop, kind, address]], p:{code:[shop, price, days old, ...]}}"""
import sys, os, re, json, datetime as D
import pandas as pd
OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True); SRC = 'https://storage.data.gov.my/pricecatcher/'
now = (D.datetime.utcnow() + D.timedelta(hours=8)).date(); DAYS = 14

def month(y, m):
    try: return pd.read_parquet(f'{SRC}pricecatcher_{y}-{m:02d}.parquet')
    except Exception as e: print('no file', y, m, type(e).__name__); return None
first = now.replace(day=1); prev = first - D.timedelta(days=1)
T = [t for t in (month(now.year, now.month), month(prev.year, prev.month) if now.day <= DAYS + 2 else None) if t is not None]
if not T: sys.exit('no prices')
d = pd.concat(T); d['date'] = pd.to_datetime(d['date']).dt.date
item = pd.read_parquet(SRC + 'lookup_item.parquet'); shop = pd.read_parquet(SRC + 'lookup_premise.parquet').dropna(subset=['premise', 'district', 'state'])
last = d.date.max(); d = d[d.date > last - D.timedelta(days=DAYS)]
shop = shop[shop.premise_type.str.contains('Mini|Raya|Runcit|Basah|Hyper|Serbaneka', regex=True)]
d = d[d.premise_code.isin(shop.premise_code) & (d.price > 0)]
item = item[(item.item_code > 0) & ~item.item.str.contains(r'\bBABI\b', na=True, regex=True) & item.item_group.str.contains('SEGAR|KERING|BERBUNGKUS|MINUMAN|KEBERSIHAN|BAYI', na=False)]
d = d[d.item_code.isin(item.item_code)]
med = d.groupby('item_code').price.median(); cnt = d.groupby('item_code').premise_code.nunique()
m = d.item_code.map(med); n0 = len(d); d = d[(d.price >= m * .45) & (d.price <= m * 2.5)]      # typing slips such as 0.01 or 3199
print('prices', n0, 'dropped', n0 - len(d), 'last day', last)
d = d.sort_values('date').drop_duplicates(['premise_code', 'item_code'], keep='last')

KEEP = {'KK', 'TF', 'AEON', 'NSK', 'KPDN', 'UTC', 'II', 'III', 'IV', 'SMO', 'FM', 'BMS', 'MR', 'PKNS', 'FELDA', 'LRT', 'KTM', 'USJ', 'SS', 'TKC', 'QBB', 'ABC', 'F&N', 'M&S', 'S.K.', 'NGP', 'SMA', 'HL', 'TWR', 'TQR', '3A', 'A&W', 'SST5%'}
def nice(s):
    s = re.sub(r'[\s]+', ' ', str(s)).strip(' ,')
    return ' '.join(w if w.strip('(),') in KEEP or not re.search(r'[A-Z]', w) else re.sub(r"[A-Za-zÀ-ÿ][A-Za-zÀ-ÿ']*", lambda k: k[0][0].upper() + k[0][1:].lower(), w) for w in s.split(' '))
def name(s):
    s = re.sub(r'\s*\((?:BERAT |SAIZ )?(?:ANTARA|≤|≥|b\W)[^)]*\)', '', s, flags=re.I); s = re.sub(r'\s*\((?:PELBAGAI[^)]*|BERBUNGKUS|KOTAK|BOTOL|PAKET|TIN|1KG|550g|IMPORT ?)\)|\s*PELBAGAI JENAMA|\s*\*|\(CHICKEN [A-Z]+\)|\(MUTTON\)|\((?:CAPSICUM|CAULIFLOWER|LEEK)\)', '', s)
    s = re.sub(r"'PELBAGAI PERISA'", '', s); s = s.replace('TEPUNG GANDUM NGP (BERBUNGKUS, CAP', 'TEPUNG GANDUM (CAP').replace('WHOLE LEG AYAM', 'KAKI AYAM PENUH (WHOLE LEG)').replace('THIGH AYAM', 'PEHA ATAS AYAM (THIGH)').replace('KRIMER', 'SUSU PEKAT').replace('BUAH-BUAHAN', 'BUAH')
    s = re.sub(r'\(KECUALI[^)]*\)?|\(TIDAK TERMASUK PAHA - ([A-Z ]+)\)', lambda k: f'({k[1]})' if k[1] else '', s); s = re.sub(r'\s*-\s*$', '', re.sub(r' +', ' ', s)).strip()
    if s.count('(') > s.count(')'): s += ')'
    return nice(s)
def group(g, c):
    for k, v in (('AYAM|TELUR', 'ayam'), ('DAGING', 'daging'), ('LAUT|IKAN DARAT', 'ikan'), ('SAYUR|BAWANG|KENTANG|CILI KERING|KELAPA$', 'sayur'), ('BUAH', 'buah'), ('BERAS|TEPUNG$|BIHUN|MEE|MI SEGERA|KACANG', 'beras'), ('BAYI|LAMPIN', 'bayi'), ('MINYAK', 'minyak'), ('MINUM|SUSU TEPUNG', 'minum'), ('RUMAH', 'rumah'), ('DIRI', 'diri')):
        if re.search(k, c) and not (v == 'beras' and 'SUSU' in c): return v
    return 'bumbu'
def size(u):
    s = str(u).lower().replace('±', '').replace('+-', '').strip()
    k = re.match(r'(\d+)\s*x\s*([\d.]+)\s*(kg|g|ml|liter|l)\b', s) or re.match(r'()([\d.]+)\s*(kg|g|gm|ml|liter|l)\b', s)
    if k: q = float(k[1] or 1) * float(k[2]); t = k[3]; return (round(q * 1000, 1) if t in ('kg', 'liter', 'l') else q), 'ml' if t in ('ml', 'liter', 'l') else 'g'
    k = re.match(r'(\d+)\s*(biji|beg|batang|keping)', s); return (float(k[1]), 'n') if k else (1, 'p')
I = []
for r in item.itertuples():
    if cnt.get(r.item_code, 0) < 5: continue
    q, k = size(r.unit); loose = int(k == 'g' and q == 1000 and bool(re.search('SEGAR|KERING', r.item_group)) and not re.search('MEE', r.item_category))
    u = re.sub(r'(?i)(\d)\s*(kg|g|ml|liter|biji|beg|batang)\b', lambda z: z[1] + ' ' + z[2].lower(), str(r.unit).replace('+-', '').strip())
    I.append([int(r.item_code), name(r.item), u, group(r.item_group, r.item_category), int(q) if q == int(q) else q, k, round(float(med[r.item_code]), 2), loose])
ok = {x[0] for x in I}; d = d[d.item_code.isin(ok)]

# one key per district; a few are joined because people shop across them
JOIN = {('Johor', 'Ledang'): 'Tangkak', ('Selangor', 'Petaling Jaya'): 'Petaling', ('Kelantan', 'Dabong'): 'Kuala Krai', ('Negeri Sembilan', 'Johol'): 'Kuala Pilah', ('Sarawak', 'Kota Padawan'): 'Kuching', ('Sarawak', 'Sibujaya'): 'Sibu', ('Sarawak', 'Batu Niah'): 'Miri', ('Sarawak', 'Bekenu'): 'Miri', ('Sarawak', 'Engkelili'): 'Sri Aman', ('Sabah', 'Membakut'): 'Beaufort', ('Sabah', 'Kimanis'): 'Papar', ('Sabah', 'Sook'): 'Keningau', ('Sabah', 'Tamparuli'): 'Tuaran'}
def place(s, x):
    s = s.strip(); x = x.strip()
    if 'Kuala Lumpur' in s: return 'Kuala Lumpur', ''
    if 'Labuan' in s: return 'Labuan', ''
    if 'Putrajaya' in s: return 'Putrajaya & Cyberjaya', ''
    if s == 'Perlis': return 'Perlis', ''
    return JOIN.get((s, x), x), s
shop['pl'] = [place(a, b) for a, b in zip(shop.state, shop.district)]; key = lambda p: re.sub(r'[^a-z]+', '-', (p[1] + ' ' + p[0]).lower()).strip('-')
S = {r.premise_code: r for r in shop.itertuples()}; by = {}
for r in d.itertuples(): by.setdefault(S[r.premise_code].pl, []).append(r)
KIND = (('Hyper', 'Pasar raya besar'), ('Mini', 'Pasar mini'), ('Raya', 'Pasar raya'), ('Runcit', 'Kedai runcit'), ('Basah', 'Pasar'), ('', 'Kedai'))
L = []; big = 0
for p, R in sorted(by.items(), key=lambda z: (z[0][1], z[0][0])):
    ks = sorted({r.premise_code for r in R}); at = {k: i for i, k in enumerate(ks)}; P = {}
    for r in sorted(R, key=lambda r: r.price): P.setdefault(str(r.item_code), []).extend([at[r.premise_code], round(float(r.price), 2), (last - r.date).days])
    K = [[re.sub(r'\s*\b(Sdn\.? ?Bhd\.?|\(M\)|Berhad)', '', nice(S[k].premise), flags=re.I).strip(' ,.'), next(v for a, v in KIND if a in S[k].premise_type), nice(re.sub(r'[\r\n]+', ' ', str(S[k].address or '')))[:110].strip(' ,')] for k in ks]
    j = json.dumps({'d': str(last), 'k': K, 'p': P}, ensure_ascii=False, separators=(',', ':')); big = max(big, len(j)); open(f'{OUT}/{key(p)}.json', 'w').write(j); L.append([key(p), p[0], p[1], len(ks)])
NEAR = {'Kulai': 'Johor Bahru', 'Bandar Baharu': 'Kulim', 'Lojing': 'Gua Musang', 'Jempol': 'Bahau', 'Cameron Highlands': 'Lipis', 'Larut dan Matang': 'Larut, Matang & Selama', 'Selama': 'Larut, Matang & Selama', 'Kampar': 'Kinta', 'Kinabatangan': 'Sandakan', 'Beluran': 'Sandakan', 'Telupid': 'Sandakan', 'Tongod': 'Keningau', 'Samarahan': 'Kota Samarahan', 'Asajaya': 'Kota Samarahan', 'Lubok Antu': 'Sri Aman', 'Saratok': 'Betong', 'Pusa': 'Betong', 'Kabong': 'Betong', 'Daro': 'Mukah', 'Matu': 'Mukah', 'Belaga': 'Kapit', 'Bukit Mabong': 'Kapit', 'Subis': 'Miri', 'Beluru': 'Miri', 'Telang Usan': 'Marudi', 'Tebedu': 'Serian', 'Putrajaya': 'Putrajaya & Cyberjaya'}
M = {}
for x in json.load(open(os.path.dirname(os.path.abspath(__file__)) + '/../web/daerah.json')):
    q = [l for l in L if l[1] == NEAR.get(x[0], x[0]) and (not x[1] or not l[2] or l[2] == x[1])]
    if q: M[x[3]] = q[0][0]
    else: print('no prices for', x[0], x[1])
w = lambda f, o: open(f'{OUT}/{f}.json', 'w').write(json.dumps(o, ensure_ascii=False, separators=(',', ':')))
w('barang', {'d': str(last), 'i': I}); w('daerah', {'d': str(last), 'l': L, 'm': M})
print('items', len(I), 'districts', len(L), 'shops', sum(l[3] for l in L), 'prices', len(d), 'largest file', big)
if len(I) < 200 or len(L) < 100 or len(d) < 80000 or (now - last).days > 21: sys.exit('too little')
