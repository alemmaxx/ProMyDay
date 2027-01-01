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
# Since 1 Jan 2027 Selangor has nine zones and Sarawak twelve, and JAKIM gave the old codes new meanings (SWK08 was Kuching, now Sibu).
# The app calls them SLG.. and SRK.., so a phone that still holds an old code can never read another district's times by mistake.
name = lambda z: z.replace("SGR", "SLG").replace("SWK", "SRK")
# the zone names this app was made for: when JAKIM changes them again, stop here and keep the times we have until tools/daerah.py is checked
names = "\n".join(sorted(f'{q["jakimCode"]} {q["daerah"]}' for q in zones)) + "\n"
known = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), "zon.txt")).read()
if names != known: print("ZONES CHANGED", sorted(set(names.split("\n")) ^ set(known.split("\n")))); sys.exit(1)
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
        json.dump({"z": name(z), "s": S.isoformat(), "src": src, "d": rows}, open(f"{out}/{name(z)}.json", "w"), separators=(",", ":")); ok.append(z)
    print(z, src, len(rows), "days, empty", rows.count(""), "today", d.get(T)); time.sleep(.3)
zones = [q for q in zones if q["jakimCode"] in ok]
json.dump(sorted([[name(q["jakimCode"]), q["negeri"] + ": " + q["daerah"]] for q in zones], key=lambda x: x[1]), open(out + "/zon.json", "w"), ensure_ascii=False, separators=(",", ":"))
# versions of the app from before the change still ask for the old zones: give each the district most people there live in
for old, new in (("SGR01", "SLG03"), ("SGR02", "SLG07"), ("SGR03", "SLG08"), ("SWK01", "SRK03"), ("SWK02", "SRK05"), ("SWK03", "SRK06"), ("SWK04", "SRK08"), ("SWK05", "SRK09"), ("SWK06", "SRK10"), ("SWK07", "SRK11"), ("SWK08", "SRK12"), ("SWK09", "SRK02")): json.dump({**json.load(open(f"{out}/{new}.json")), "z": old}, open(f"{out}/{old}.json", "w"), separators=(",", ":"))
# the Mufti's own 2027 timetable (PDF), a few days of three districts
for z, g, x in (("SLG03", "2027-01-01", "060407181319164219162031"), ("SLG05", "2027-01-01", "060307171319164219172031"), ("SLG07", "2027-01-01", "060607191320164319172032"), ("SLG03", "2027-07-01", "055307081320164519282043"), ("SLG05", "2027-07-01", "055307081319164519272042"), ("SLG07", "2027-07-01", "055407081321164719302045")):
    b = json.load(open(f"{out}/{z}.json")); i = (D.date.fromisoformat(g) - D.date.fromisoformat(b["s"])).days
    if 0 <= i < len(b["d"]): print("mufti", z, g, b["d"][i], "OK" if b["d"][i] == x else "DIFFERENT " + x); assert b["d"][i] == x
try:
    a = json.load(open(out + "/SLG03.json")); print("SLG03 to", S + D.timedelta(len(a["d"]) - 1), a["src"])
    j = get(f"https://api.waktusolat.app/v2/solat/SGR03?year={T.year}&month={T.month}"); p = next(p for p in j["prayers"] if int(p["day"]) == T.day)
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
sys.exit(0 if len(ok) > 50 and "SGR03" in ok and len(a["d"]) > (T - S).days + 3 else 1)
