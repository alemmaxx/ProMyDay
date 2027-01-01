import json,urllib.request as U,urllib.parse as Q,datetime as D,re
def g(u,d=None):
    return json.loads(U.urlopen(U.Request(u,data=d and Q.urlencode(d).encode(),headers={'User-Agent':'Mozilla/5.0'}),timeout=40).read())
MY=D.timezone(D.timedelta(hours=8));K=('fajr','syuruk','dhuhr','asr','maghrib','isha')
for i in range(1,11):
    z=f'SGR{i:02}'
    try:
        j=g('https://www.e-solat.gov.my/index.php?r=esolatApi/takwimsolat&period=duration&zone='+z,{'datestart':'2027-01-01','dateend':'2027-07-01'});p=j['prayerTime'];print(z,'ESOLAT',len(p),[' '.join(x[k][:5] for k in K) for x in (p[0],p[86],p[-1])])
    except Exception as e:print(z,'E',repr(e)[:150])
    try:
        j=g(f'https://api.waktusolat.app/v2/solat/{z}?year=2027&month=1');p=j['prayers'][0];print(z,'COMM',' '.join(D.datetime.fromtimestamp(p[k],MY).strftime('%H:%M') for k in K))
    except Exception as e:print(z,'C',repr(e)[:100])
print([x for x in g('https://api.waktusolat.app/zones') if x['jakimCode'].startswith('SGR')])
