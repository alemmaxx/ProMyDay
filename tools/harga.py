"""Shop prices (PriceCatcher, KPDN and DOSM, data.gov.my, CC BY 4.0) -> small files for the app, one per district: python3 tools/harga.py OUT
barang.json {d, i:[[code, name, unit, group, size, kind g|ml|n|p, usual price, 1 if sold loose by weight]]}
daerah.json {d, l:[[key, name, state, shops]], m:{weather district: key}}      <key>.json {d, k:[[shop, kind, address]], p:{code:[shop, price, days old, ...]}}"""
import sys, os, re, json, datetime as D
import pandas as pd
OUT = sys.argv[1]; os.makedirs(OUT, exist_ok=True); SRC = 'https://storage.data.gov.my/pricecatcher/'
now = (D.datetime.now(D.timezone.utc) + D.timedelta(hours=8)).date(); DAYS = 14

def month(y, m):
    try: return pd.read_parquet(f'{SRC}pricecatcher_{y}-{m:02d}.parquet')
    except Exception as e: print('no file', y, m, type(e).__name__); return None
first = now.replace(day=1); prev = first - D.timedelta(days=1)
T = [t for t in (month(now.year, now.month), month(prev.year, prev.month) if now.day <= DAYS + 2 else None) if t is not None]
if not T: sys.exit('no prices')
d = pd.concat(T); d['date'] = pd.to_datetime(d['date']).dt.date
item = pd.read_parquet(SRC + 'lookup_item.parquet'); shop = pd.read_parquet(SRC + 'lookup_premise.parquet').dropna(subset=['premise', 'district', 'state'])
last = d.date.max(); d = d[d.date > last - D.timedelta(days=DAYS)]
shop = shop[shop.premise_type.str.contains('Mini|Raya|Runcit|Basah|Hyper|Serbaneka|Borong', regex=True)]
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
    s = re.sub(r"'PELBAGAI PERISA'", '', s); s = s.replace('TEPUNG GANDUM NGP (BERBUNGKUS, CAP', 'TEPUNG GANDUM (CAP').replace('WHOLE LEG AYAM', 'KAKI AYAM PENUH (WHOLE LEG)').replace('THIGH AYAM', 'PEHA ATAS AYAM (THIGH)').replace('KRIMER MANIS PEKAT', 'SUSU PEKAT MANIS').replace('KRIMER MANIS', 'SUSU PEKAT MANIS').replace('BUAH-BUAHAN', 'BUAH')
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
    u = re.sub(r'(?i)(\d)\s*(kg|g|ml|liter|biji|beg|batang)\b', lambda z: z[1] + ' ' + z[2].lower(), str(r.unit).replace('+-', '').replace(' X ', ' x ').strip())
    I.append([int(r.item_code), name(r.item), u, group(r.item_group, r.item_category), int(q) if q == int(q) else q, k, round(float(med[r.item_code]), 2), loose])
# same name and size twice: tell them apart by the count per kilo, otherwise keep the one more shops sell
raw = dict(zip(item.item_code, item.item)); seen = {}
for x in sorted(I, key=lambda x: -cnt[x[0]]):
    k = (x[1], x[2])
    if k in seen:
        q = re.search(r'ANTARA\D*(\d+)\D+?(\d+)', raw[x[0]]); x[1] = f'{x[1]} ({q[1]}-{q[2]} ekor)' if q else ''
    seen[k] = 1
I = [x for x in I if x[1]]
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
KIND = (('Hyper', 'Pasar raya besar'), ('Mini', 'Pasar mini'), ('Raya', 'Pasar raya'), ('Runcit', 'Kedai runcit'), ('Basah', 'Pasar'), ('Borong', 'Pasar'), ('', 'Kedai'))
try: import urllib.request; W9 = json.loads(urllib.request.urlopen('https://raw.githubusercontent.com/alemmaxx/ProMyDay/kedai/kedai.json', timeout=60).read())
except Exception as e: W9 = {}; print('no places', type(e).__name__)
L = []; big = 0; C = {}
for p, R in sorted(by.items(), key=lambda z: (z[0][1], z[0][0])):
    ks = sorted({r.premise_code for r in R}); at = {k: i for i, k in enumerate(ks)}; P = {}
    for r in sorted(R, key=lambda r: r.price): P.setdefault(str(r.item_code), []).extend([at[r.premise_code], round(float(r.price), 2), (last - r.date).days])
    K = [[re.sub(r'\s*\b(Sdn\.? ?Bhd\.?|\(M\)|Berhad)', '', nice(S[k].premise), flags=re.I).strip(' ,.'), next(v for a, v in KIND if a in S[k].premise_type), nice(re.sub(r'[\r\n]+', ' ', str(S[k].address or '')))[:110].strip(' ,')] + W9.get(str(k), [])[:3] for k in ks]
    C[key(p)] = [round(v * 100) for x in K if len(x) > 3 for v in x[3:5]]
    j = json.dumps({'d': str(last), 'k': K, 'p': P}, ensure_ascii=False, separators=(',', ':')); big = max(big, len(j)); open(f'{OUT}/{key(p)}.json', 'w').write(j); L.append([key(p), p[0], p[1], len(ks)])
NEAR = {'Kulai': 'Johor Bahru', 'Bandar Baharu': 'Kulim', 'Lojing': 'Gua Musang', 'Jempol': 'Bahau', 'Cameron Highlands': 'Lipis', 'Larut dan Matang': 'Larut, Matang & Selama', 'Selama': 'Larut, Matang & Selama', 'Kampar': 'Kinta', 'Kinabatangan': 'Sandakan', 'Beluran': 'Sandakan', 'Telupid': 'Sandakan', 'Tongod': 'Keningau', 'Samarahan': 'Kota Samarahan', 'Asajaya': 'Kota Samarahan', 'Lubok Antu': 'Sri Aman', 'Saratok': 'Betong', 'Pusa': 'Betong', 'Kabong': 'Betong', 'Daro': 'Mukah', 'Matu': 'Mukah', 'Belaga': 'Kapit', 'Bukit Mabong': 'Kapit', 'Subis': 'Miri', 'Beluru': 'Miri', 'Telang Usan': 'Marudi', 'Tebedu': 'Serian', 'Putrajaya': 'Putrajaya & Cyberjaya'}
M = {}
for x in json.load(open(os.path.dirname(os.path.abspath(__file__)) + '/../web/daerah.json')):
    q = [l for l in L if l[1] == NEAR.get(x[0], x[0]) and (not x[1] or not l[2] or l[2] == x[1])]
    if q: M[x[3]] = q[0][0]
    else: print('no prices for', x[0], x[1])
w = lambda f, o: open(f'{OUT}/{f}.json', 'w').write(json.dumps(o, ensure_ascii=False, separators=(',', ':')))
# everyday names -> which items count as that thing (any brand, the app takes the cheapest at each shop)
A = []
for ln in '''ayam,ayam bersih,ayam seekor,chicken:^Ayam Bersih
telur,telur ayam,egg,eggs:^Telur Ayam Gred B
paha ayam,drumstick:^Paha Ayam
dada ayam,isi ayam,chicken breast:^Dada Ayam
kepak ayam,chicken wing:^Kepak Ayam
kaki ayam:^Kaki Ayam
daging,daging lembu,beef:^Daging Lembu Tempatan
daging kerbau,daging import,daging batu:^Daging Kerbau
kambing,daging kambing,mutton:^Daging Kambing Bebiri Import Bertulang
kembung,ikan kembung:^Ikan Kembung$
ikan,ikan cencaru,cencaru:^Ikan Cencaru
ikan selar,selar:^Ikan Selar Kuning
ikan pelata,pelata:^Ikan Selar/Pelata
ikan keli,keli:^Ikan Keli
tilapia,ikan tilapia:^Ikan Tilapia
siakap,ikan siakap:^Ikan Siakap
ikan bawal,bawal:^Ikan Bawal Hitam
bawal putih:^Ikan Bawal Putih
tenggiri,ikan tenggiri:^Ikan Tenggiri
tongkol,ikan tongkol,ikan aya:^Ikan Tongkol
selayang,ikan selayang,ikan sardin:^Ikan Selayang
kerisi,ikan kerisi:^Ikan Kerisi
jenahak,ikan jenahak:^Ikan Jenahak
ikan merah:^Ikan Merah
sotong,squid:^Sotong$
ketam,crab:^Ketam
udang,prawn,prawns:^Udang Putih/Vannamei
udang kering:^Udang Kering
cili,cili merah,cili besar,chili:^Cili Merah
cili api,cili padi:^Cili Api
cili hijau:^Cili Hijau
cili kering,cili kering kerinting:^Cili Kering
halia,ginger:^Halia
lengkuas:^Lengkuas
kunyit hidup:^Kunyit Hidup
bendi,kacang bendi:^Kacang Bendi
kacang panjang:^Kacang Panjang
kacang buncis,buncis:^Kacang Buncis
kubis,kobis,kubis bulat,cabbage:^Kubis Bulat
kubis bunga,bunga kubis,cauliflower:^Kubis Bunga
brokoli,broccoli:^Brokoli
bayam,spinach:^Bayam
sawi:^Sawi Hijau
kangkung:^Kangkung
kailan:^Kailan
sayur:^(Sawi Hijau|Kangkung|Bayam)
lobak,lobak merah,carrot:^Lobak Merah
lobak putih:^Lobak Putih
timun,cucumber:^Timun
tomato:^Tomato
terung:^Terung
lada benggala,capsicum:^Lada Benggala
kentang,ubi kentang,potato:^Ubi Kentang
bawang,bawang besar,onion:^Bawang Besar
bawang merah,bawang kecil,bawang kecil merah,shallot:^Bawang Kecil Merah
bawang putih,garlic:^Bawang Putih
kelapa:^Kelapa Biji
kelapa parut:^Kelapa Parut
santan,santan kotak,santan kara:^Santan Kelapa Jenama (Kara|Harmuni)
santan segar:^Santan Kelapa Segar .Biasa
limau nipis:^Limau Nipis
limau,limau kasturi:^Limau Kasturi
betik,papaya:^Betik
pisang,banana:^Pisang
tembikai,watermelon:^Tembikai Merah
tembikai susu:^Tembikai Susu
anggur,grapes:^Anggur
nenas,pineapple:^Nenas
jambu,jambu batu,guava:^Jambu Batu
buah naga,dragon fruit:^Dragon
beras,rice:^Beras
tepung,tepung gandum,flour:^Tepung Gandum
tepung naik sendiri:^Tepung Naik
bihun,mihun,meehoon:^Bihun
mee,mi,mee kuning,mi kuning:^Mee Kuning
maggi,mi segera,mee segera,maggi kari,instant noodles:^Maggi Mi
kacang tanah,peanut:^Kacang Tanah
kacang dal,dal:^Kacang Dal
gula,gula pasir,gula putih,sugar:^Gula Putih
gula merah,gula melaka:^Gula Merah
garam,salt:^Garam
minyak,minyak masak,cooking oil:^Minyak Masak (Tulen|Sebatian)
minyak paket,minyak masak paket,minyak peket:^Minyak Masak Paket
minyak jagung,corn oil:^Minyak Jagung
minyak sapi,ghee:^Minyak Sapi
marjerin,majerin,margarine:^Marjerin
planta:^Marjerin Planta
mentega,butter:^Mentega Anchor
buttercup:^Lepaan Buttercup
jem,jem strawberi,jam:^Jem
mentega kacang,peanut butter:^Mentega Kacang
keju,cheese:Chesdale
kicap,kicap manis,soy sauce:^Kicap
sos,sos cili,chili sauce:^Sos Cili
sos tomato,ketchup:^Sos Tomato
sos tiram,oyster sauce:^Sos Tiram
sardin,sardin tin,sardines:^Sardin Cap
kari,serbuk kari,rempah kari,curry powder:^Serbuk Kari Ayam|^Serbuk Kari Daging
serbuk kari ikan,kari ikan:^Serbuk Kari Ikan
serbuk cili,serbuk cabai:^Serbuk Cili
serbuk kunyit,kunyit,kunyit serbuk:^Serbuk Kunyit
rempah sup,serbuk sup,sup:^Serbuk Perencah Sup
tom yam,tomyam,kiub tom yam:^Kiub Sup Tom Yam
asam jawa:^Asam Jawa
mayonis,mayonnaise,mayo:^Mayonis
serbuk penaik,baking powder:^Serbuk Penaik
milo:^Milo
kopi,nescafe,coffee:^(Nescafe Classic|Indocafe)
kopi 3 in 1,nescafe 3 in 1:^Nescafe 3
teh,teh uncang,tea:^Teh (Boh|Lipton)
susu,susu segar,susu kotak,milk,fresh milk:^Susu (Segar Dutch|Marigold)
susu pekat,susu manis,susu pekat manis,condensed milk:^Susu Pekat
susu tepung:^Susu Tepung
kordial,sirap,sunquick:^Kordial
coke,cola,coca cola:^Coca Cola
100plus,100 plus:^100 Plus
yogurt,yogert:^Yogurt
oat,oats:^Quaker
lampin,pampers,diapers:^(Drypers|Huggies|Petpet)
bubur bayi,cerelac:^Nestle Cerelac Beras
ubat gigi,toothpaste:^Ubat Gigi (Colgate|Darlie)
berus gigi,toothbrush:^Berus Gigi
syampu,shampoo:^Syampu (Rejoice|Sunsilk)
sabun mandi,body wash,sabun badan:^Sabun Mandian
deodoran,deodorant:^Deodoran
sabun baju,sabun basuh,sabun serbuk,sabun basuh baju,detergent:^Sabun (Serbuk Breeze|Daia|Detergen)
sabun pinggan,sabun basuh pinggan,sunlight,dishwash:^Sabun Pencuci Sunlight
pelembut,pelembut pakaian,downy,softener:^Pelembut
clorox,peluntur,bleach:^Peluntur
pencuci lantai,sabun lantai,floor cleaner:^Pencuci'''.split('\n'):
    a, q = ln.split(':', 1); q = re.compile(q); c = [x[0] for x in I if q.search(x[1])]
    if c: A.append([a.split(','), c])
    else: print('no item for', a)
w('barang', {'d': str(last), 'i': I, 'a': A}); w('daerah', {'d': str(last), 'l': L, 'm': M, 'c': C})
print('items', len(I), 'districts', len(L), 'shops', sum(l[3] for l in L), 'prices', len(d), 'largest file', big)
if len(I) < 200 or len(L) < 100 or len(d) < 80000 or (now - last).days > 21: sys.exit('too little')
