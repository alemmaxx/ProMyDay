#!/usr/bin/env python3
"""Prayer times for every JAKIM zone, and the weather districts, as small files for the app.
Official e-Solat first; the community copy (api.waktusolat.app) only when e-Solat does not answer.
usage: solat.py OUTDIR"""
import json, os, re, sys, time, datetime as D, urllib.request, urllib.parse
out = sys.argv[1]; os.makedirs(out, exist_ok=True)
MY = D.timezone(D.timedelta(hours=8)); T = D.datetime.now(MY).date(); S = T.replace(day=1)
E = D.date(S.year + (1 if S.month > 1 else 0), 12, 31)
MON = {m: i + 1 for i, m in enumerate("Jan Feb Mac Apr Mei Jun Jul Ogos Sep Okt Nov Dis".split())} | {m: i + 1 for i, m in enumerate("Jan Feb Mar Apr May Jun Jul Aug Sep Oct Nov Dec".split())}

def get(u, data=None, tries=3):
    for i in range(tries):
        try:
            q = urllib.request.Request(u, data=data and urllib.parse.urlencode(data).encode(), headers={"User-Agent": "Mozilla/5.0 (ProMyDay build)"})
            with urllib.request.urlopen(q, timeout=40) as r: return json.loads(r.read())
        except Exception as e:
            err = e; time.sleep(2 + 3 * i)
    raise err
hm = lambda s: re.sub(r"\D", "", s)[:4].zfill(4)
def good(x):
    f = [int(x[i:i + 2]) * 60 + int(x[i + 2:i + 4]) for i in range(0, 24, 4)]
    return len(x) == 24 and f == sorted(f) and 235 <= f[0] <= 405 and 700 <= f[2] <= 825 and 1070 <= f[4] <= 1190 and f[5] <= 1275

HIJ = {}      # Gregorian date -> Hijri date of the JAKIM calendar
def esolat(z):
    d = {}
    for a, b in ((S, D.date(S.year, 12, 31)), (D.date(E.year, 1, 1), E)) if E.year != S.year else ((S, E),):
        j = get("https://www.e-solat.gov.my/index.php?r=esolatApi/takwimsolat&period=duration&zone=" + z, {"datestart": a.isoformat(), "dateend": b.isoformat()}, 2)
        for p in j.get("prayerTime") or []:
            m = re.match(r"(\d+)-(\w+)-(\d+)", p["date"])
            g = D.date(int(m[3]), MON[m[2]], int(m[1])); HIJ[g] = p.get("hijri", "")
            d[g] = "".join(hm(p[k]) for k in ("fajr", "syuruk", "dhuhr", "asr", "maghrib", "isha"))
    return d
def community(z):
    d = {}; y, m = S.year, S.month
    while D.date(y, m, 1) <= E:
        try: j = get(f"https://api.waktusolat.app/v2/solat/{z}?year={y}&month={m}", tries=2)
        except Exception: break
        for p in j.get("prayers") or []:
            d[D.date(y, m, int(p["day"]))] = "".join(D.datetime.fromtimestamp(p[k], MY).strftime("%H%M") for k in ("fajr", "syuruk", "dhuhr", "asr", "maghrib", "isha"))
        m += 1
        if m > 12: y, m = y + 1, 1
        time.sleep(.4)
    return d

zones = get("https://api.waktusolat.app/zones")
print(len(zones), "zones", zones[0]); assert len(zones) > 50
official = True; ok = []; n = (E - S).days + 1
for q in zones:
    z = q["jakimCode"]; d = {}; src = "e-solat"
    if official:
        try: d = esolat(z)
        except Exception as e:
            print(z, "e-solat:", repr(e)[:120])
            if not ok: official = False     # it does not answer from here: do not keep knocking
    if not d or not good(d.get(T, "0" * 24)): d = community(z); src = "waktusolat.app"
    rows = [d.get(S + D.timedelta(i), "") for i in range(n)]; rows = [x if x and good(x) else "" for x in rows]
    while rows and not rows[-1]: rows.pop()
    if rows and rows[(T - S).days if (T - S).days < len(rows) else -1]:
        json.dump({"z": z, "s": S.isoformat(), "src": src, "d": rows}, open(f"{out}/{z}.json", "w"), separators=(",", ":")); ok.append(z)
    print(z, src, len(rows), "days, empty", rows.count(""), "today", d.get(T)); time.sleep(.3)
zones = [q for q in zones if q["jakimCode"] in ok]
json.dump(sorted([[q["jakimCode"], q["negeri"] + ": " + q["daerah"]] for q in zones], key=lambda x: x[1]), open(out + "/zon.json", "w"), ensure_ascii=False, separators=(",", ":"))
try:
    a = json.load(open(out + "/SGR01.json")); print("SGR01 to", S + D.timedelta(len(a["d"]) - 1), a["src"])
    j = get(f"https://api.waktusolat.app/v2/solat/SGR01?year={T.year}&month={T.month}"); p = next(p for p in j["prayers"] if int(p["day"]) == T.day)
    print("second source today:", "".join(D.datetime.fromtimestamp(p[k], MY).strftime("%H%M") for k in ("fajr", "syuruk", "dhuhr", "asr", "maghrib", "isha")), "file:", a["d"][(T - S).days])
except Exception as e: print("compare", repr(e))
starts = [[HIJ[g], g.isoformat()] for g in sorted(HIJ) if re.fullmatch(r"\d{4}-\d\d-01", HIJ[g])]
first = min(HIJ) if HIJ else None
if first and not HIJ[first].endswith("-01"): h = HIJ[first]; starts.insert(0, [h[:8] + "01", (first - D.timedelta(int(h[8:]) - 1)).isoformat()])
print("hijri today", HIJ.get(T), "months", starts)
if len(starts) > 10: json.dump(starts, open(out + "/hijri.json", "w"), separators=(",", ":"))
loc = {}
try:
    for x in get("https://api.data.gov.my/weather/forecast?limit=5000"):
        l = x["location"]
        if l["location_id"].startswith("Ds"): loc[l["location_id"]] = l["location_name"]
    print("weather sample", x)
except Exception as e: print("weather", repr(e))
json.dump(sorted(loc.items(), key=lambda x: x[1]), open(out + "/lokasi.json", "w"), ensure_ascii=False, separators=(",", ":"))
print(len(ok), "zones saved,", len(loc), "districts")
sys.exit(0 if len(ok) > 50 and "SGR01" in ok and len(a["d"]) > (T - S).days + 3 else 1)
