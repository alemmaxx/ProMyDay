"""The 7 day forecast of every district (MET Malaysia, api.data.gov.my) in one small file, so phones never have to ask the government's server: python3 tools/cuaca.py OUT
cuaca.json {t: when made, l: {Ds057: [[date, "chm", max, min]]}}   c = cerah, h = hujan, m = mendung for morning, afternoon, night (same rule as wk in index.html)"""
import sys, os, re, json, time, datetime as D, urllib.request
out = sys.argv[1]; os.makedirs(out, exist_ok=True); today = str((D.datetime.now(D.timezone.utc) + D.timedelta(hours=8)).date())
def get(q):
    for i in range(4):
        try:
            with urllib.request.urlopen(urllib.request.Request('https://api.data.gov.my/weather/forecast?' + q, headers={'User-Agent': 'ProMyDay build'}), timeout=60) as r: return json.loads(r.read())
        except Exception as e: err = e; print('again', q, type(e).__name__, e); time.sleep(20 + 20 * i)      # 4 requests a minute
    raise err
def wk(t):
    t = (t or '').lower()
    return 'c' if re.search('tiada hujan|cerah', t) else 'h' if re.search('hujan|ribut', t) else 'm' if re.search('mendung|awan|jerebu|kabus', t) else 'c'
L = {}
for x in get('limit=5000&contains=Ds@location__location_id'):
    k = x['location']['location_id']
    if re.fullmatch(r'Ds\d{3}', k) and x['date'] >= today: L.setdefault(k, {})[x['date']] = [x['date'], ''.join(wk(x.get(p + '_forecast')) for p in ('morning', 'afternoon', 'night')), x.get('max_temp') or 0, x.get('min_temp') or 0]
need = {d[3] for d in json.load(open(os.path.dirname(os.path.abspath(__file__)) + '/../web/daerah.json'))}; miss = sorted(need - set(L))
json.dump({'t': int(time.time()), 'l': {k: [v[d] for d in sorted(v)][:8] for k, v in sorted(L.items())}}, open(out + '/cuaca.json', 'w'), separators=(',', ':'))
print('districts', len(L), 'days', min(map(len, L.values()), default=0), 'to', max(map(len, L.values()), default=0), 'missing', miss)
if len(need) - len(miss) < 140: sys.exit('too little')
