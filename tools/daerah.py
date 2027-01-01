#!/usr/bin/env python3
"""District borders (DOSM open data, CC BY 4.0) -> web/daerah.json: which JAKIM prayer zone and weather district a place belongs to.
usage: daerah.py administrative_2_district.geojson lokasi.json OUT   (needs shapely)
source: https://raw.githubusercontent.com/dosm-malaysia/data-open/main/datasets/geodata/administrative_2_district.geojson"""
import json, sys
from shapely.geometry import shape
Z = {  # written from the official JAKIM zone names (solat/zon.json)
 'JHR04':'Batu Pahat|Muar|Segamat|Tangkak','JHR02':'Johor Bahru|Kota Tinggi|Mersing|Kulai','JHR03':'Kluang|Pontian',
 'KDH04':'Baling','KDH05':'Bandar Baharu|Kulim','KDH01':'Kota Setar|Kubang Pasu|Pokok Sena','KDH02':'Kuala Muda|Yan|Pendang','KDH06':'Langkawi','KDH03':'Padang Terap|Sik',
 'KTN01':'Bachok|Kota Bharu|Machang|Pasir Mas|Pasir Puteh|Tanah Merah|Tumpat|Kuala Krai','KTN02':'Gua Musang|Jeli|Kecil Lojing',
 'MLK01':'Alor Gajah|Jasin|Melaka Tengah','NGS02':'Jelebu|Kuala Pilah|Rembau','NGS03':'Port Dickson|Seremban','NGS01':'Tampin|Jempol',
 'PHG04':'Bentong|Lipis|Raub','PHG06':'Cameron Highlands','PHG03':'Jerantut|Temerloh|Maran|Bera','PHG02':'Kuantan|Pekan','PHG07':'Rompin',
 'PRK05':'Hilir Perak|Bagan Datuk|Perak Tengah|Manjung','PRK02':'Kuala Kangsar|Kinta|Kampar','PRK03':'Hulu Perak','PRK06':'Larut Dan Matang|Selama|Kerian','PRK01':'Batang Padang|Muallim',
 'PLS01':'Perlis','PNG01':'Seberang Perai Tengah|Seberang Perai Utara|Seberang Perai Selatan|Timur Laut|Barat Daya',
 'SBH01':'Sandakan|Kinabatangan','SBH04':'Tawau|Kalabakan','SBH09':'Beaufort|Kuala Penyu|Sipitang|Tenom','SBH02':'Beluran|Telupid|Tongod','SBH07':'Kota Kinabalu|Ranau|Kota Belud|Tuaran|Penampang|Papar|Putatan',
 'SBH05':'Kudat|Kota Marudu|Pitas','SBH03':'Lahad Datu|Kunak|Semporna','SBH08':'Keningau|Tambunan|Nabawan',
 # Sarawak: twelve zones since 1 Jan 2027; SRK0x in the app is JAKIM's new SWK0x (SRK01 Bario and SRK02 Merapok are smaller than a district)
 'SRK03':'Limbang|Lawas','SRK04':'Belaga','SRK05':'Miri|Marudi|Subis|Beluru|Telang Usan','SRK06':'Bintulu|Tatau|Sebauh','SRK07':'Kapit|Song|Bukit Mabong','SRK08':'Sibu|Mukah|Dalat|Kanowit|Selangau','SRK09':'Sarikei|Matu|Julau|Daro|Maradong|Pakan|Tanjung Manis','SRK10':'Lubok Antu|Sri Aman|Betong|Saratok|Pusa|Kabong','SRK11':'Serian|Simunjan|Samarahan|Asajaya|Tebedu','SRK12':'Kuching|Bau|Lundu',
 # Selangor: one zone per district since 1 Jan 2027; SLG0x in the app is JAKIM's new SGR0x (see solat.py)
 'SLG01':'Ulu Selangor','SLG02':'Gombak','SLG03':'Petaling','SLG04':'Ulu Langat','SLG05':'Sepang','SLG06':'Sabak Bernam','SLG07':'Kuala Selangor','SLG08':'Klang','SLG09':'Kuala Langat',
 'TRG02':'Besut|Setiu','TRG04':'Dungun|Kemaman','TRG03':'Hulu Terengganu','TRG01':'Kuala Terengganu|Marang|Kuala Nerus','WLY01':'W.P. Kuala Lumpur|W.P. Putrajaya','WLY02':'W.P. Labuan'}
D2Z = {d: z for z, s in Z.items() for d in s.split('|')}
NAME = {'Cameron Highlands':'Tanah Tinggi Cameron','Larut Dan Matang':'Larut, Matang Dan Selama','Ulu Langat':'Hulu Langat','Ulu Selangor':'Hulu Selangor','Maradong':'Meradong','Kecil Lojing':'Gua Musang','W.P. Kuala Lumpur':'Kuala Lumpur','W.P. Putrajaya':'Putrajaya','W.P. Labuan':'Labuan'}
loc = {n: i for i, n in json.load(open(sys.argv[2]))}; out = []
for f in json.load(open(sys.argv[1]))['features']:
    p = f['properties']; n = p['district']; g = shape(f['geometry']).buffer(0); s = g.simplify(.0025)
    polys = [q for q in (s.geoms if s.geom_type == 'MultiPolygon' else [s]) if q.area > 2e-5] or [max(getattr(s, 'geoms', [s]), key=lambda q: q.area)]
    rings = []
    for q in polys:
        for r in [q.exterior, *[h for h in q.interiors]]:      # even-odd rule: holes are just more rings
            a = []; px = py = 0
            for x, y in r.coords[:-1]:
                x, y = round(x * 1000), round(y * 1000)
                if (x, y) != (px, py): a += [x - px, y - py]
                px, py = x, y
            if len(a) >= 6: rings.append(a)
    w = NAME.get(n, n); st = '' if p['state'].startswith('W.P.') else p['state']
    out.append([w.replace('Larut, Matang Dan Selama', 'Larut dan Matang').replace('Tanah Tinggi Cameron', 'Cameron Highlands') if n != 'Kecil Lojing' else 'Lojing', st, D2Z[n], loc[w], rings])
json.dump(out, open(sys.argv[3], 'w'), separators=(',', ':'), ensure_ascii=False); print(len(out), 'districts', len({o[2] for o in out}), 'zones')
