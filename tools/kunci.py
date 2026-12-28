# lukisan skrin kunci (siang dan malam) -> android/app/src/main/res/drawable-nodpi/lock_*.webp
import io,random,sys
from playwright.sync_api import sync_playwright
from PIL import Image
OUT='android/app/src/main/res/drawable-nodpi/'
def palm(x,y,s,d):
    t,l=('#8a5a34','#2f8f57') if d else ('#4a3a3c','#1d5a4c')
    leaf=''.join(f'<path transform="rotate({a})" d="M0 0Q60 -46 128 6Q66 -14 0 0Z"/>' for a in(-150,-115,-65,-28,8,172))
    return f'<g transform="translate({x} {y}) scale({s})"><path d="M-11 0Q8 -120 24 -236L40 -232Q28 -110 14 0Z" fill="{t}"/><g transform="translate(32 -236)" fill="{l}">{leaf}</g></g>'
def house(d):
    w,win,roof,dr=('#fff3dc','#7cc4ea','#c65a2e','#8a5a34') if d else ('#c9b9a8','#ffd77a','#7a3a34','#4b3236')
    return f'''<g transform="translate(96 1130)"><g fill="{dr}"><rect x="34" y="196" width="18" height="64"/><rect x="160" y="196" width="18" height="64"/><rect x="286" y="196" width="18" height="64"/><rect x="392" y="196" width="18" height="64"/></g>
<rect x="18" y="66" width="408" height="138" rx="6" fill="{w}"/><path d="M-22 78L74 -56H370L466 78Z" fill="{roof}"/><path d="M74 -56H370L379 -43H65Z" fill="#fff" opacity=".25"/><path d="M150 78L222 -8L294 78Z" fill="{roof}"/><path d="M174 78L222 20L270 78Z" fill="{w}"/><circle cx="222" cy="58" r="11" fill="{win}"/>
<rect x="50" y="102" width="76" height="66" rx="6" fill="{win}"/><path d="M88 102V168M50 135H126" stroke="{w}" stroke-width="6"/><rect x="318" y="102" width="76" height="66" rx="6" fill="{win}"/><path d="M356 102V168M318 135H394" stroke="{w}" stroke-width="6"/>
<rect x="190" y="96" width="64" height="108" rx="6" fill="{dr}"/><circle cx="242" cy="152" r="5" fill="#ffd34d"/><path d="M182 204H262L278 226H166ZM166 232H278L294 260H150Z" fill="{dr}" opacity=".85"/></g>'''
def mosque(d):
    w,g,win=('#fffaf0','#1f8a70','#8fd0ea') if d else ('#b9b7c9','#1c5f5a','#ffd77a')
    def ar(x,y,a,b):return f'<path d="M{x} {y}V{y-b}Q{x} {y-b-a*.55} {x+a/2} {y-b-a*.8}Q{x+a} {y-b-a*.55} {x+a} {y-b}V{y}Z" fill="{win}"/>'
    return f'''<g transform="translate(640 1100)"><rect x="330" y="-120" width="40" height="350" fill="{w}"/><rect x="320" y="-40" width="60" height="16" rx="5" fill="{g}"/><path d="M326 -120H374L350 -196Z" fill="{g}"/><path d="M350 -196V-222" stroke="#ffd34d" stroke-width="7" stroke-linecap="round"/>
<rect x="20" y="70" width="290" height="160" rx="6" fill="{w}"/><path d="M62 70Q50 -34 165 -84Q280 -34 268 70Z" fill="{g}"/><path d="M96 60Q96 -20 160 -62" stroke="#fff" stroke-width="9" opacity=".25" fill="none" stroke-linecap="round"/><path d="M165 -84V-112" stroke="#ffd34d" stroke-width="7" stroke-linecap="round"/><path d="M171 -146a17 17 0 1 0 9 27a21 21 0 0 1 -9 -27Z" fill="#ffd34d"/><rect x="10" y="62" width="310" height="18" rx="6" fill="{g}"/>{ar(44,230,54,62)}{ar(136,230,58,72)}{ar(232,230,54,62)}</g>'''
SK,SH='#e9b088','#1c1a22'
def face(y,r):return f'<circle cx="0" cy="{y}" r="{r}" fill="{SK}"/><circle cx="{-r*.36}" cy="{y+r*.02}" r="{r*.1}" fill="{SH}"/><circle cx="{r*.36}" cy="{y+r*.02}" r="{r*.1}" fill="{SH}"/><path d="M{-r*.34} {y+r*.36}Q0 {y+r*.72} {r*.34} {y+r*.36}" stroke="#a4503c" stroke-width="{r*.11}" fill="none" stroke-linecap="round"/>'
def arm(x1,y1,x2,y2,c,w):return f'<path d="M{x1} {y1}Q{(x1+x2)/2+(8 if x2>x1 else -8)} {(y1+y2)/2} {x2} {y2}" stroke="{c}" stroke-width="{w}" stroke-linecap="round" fill="none"/><circle cx="{x2}" cy="{y2}" r="{w*.47}" fill="{SK}"/>'
def family():
    dad=f'''<g transform="translate(386 1640)"><path d="M-40 -150H40L36 0H6L0 -110L-6 0H-36Z" fill="#22406f"/><path d="M-44 0Q-24 -16 -4 0ZM4 0Q24 -16 44 0Z" fill="{SH}"/>{arm(-52,-292,-74,-168,'#2f6fe0',30)}{arm(52,-292,84,-176,'#2f6fe0',30)}<path d="M-62 -282Q-60 -322 -22 -324H22Q60 -322 62 -282L56 -132H-56Z" fill="#2f6fe0"/><path d="M-60 -160H60L62 -96H-62Z" fill="#ffd34d"/><path d="M-60 -140H60M-61 -118H61" stroke="#c65a2e" stroke-width="5"/><rect x="-15" y="-342" width="30" height="26" fill="{SK}"/><path d="M0 -322V-236" stroke="#1d4fae" stroke-width="5"/>{face(-376,48)}<path d="M-49 -386Q-46 -440 0 -442Q46 -440 49 -386Q0 -400 -49 -386Z" fill="{SH}"/></g>'''
    mum=f'''<g transform="translate(694 1640)"><path d="M-34 0Q-18 -14 -2 0ZM2 0Q18 -14 34 0Z" fill="{SH}"/>{arm(-46,-272,-82,-168,'#d8487c',28)}{arm(46,-272,70,-160,'#d8487c',28)}<path d="M-54 -262Q-50 -300 0 -300Q50 -300 54 -262L74 -8H-74Z" fill="#d8487c"/><g fill="#ffb3cd"><circle cx="-30" cy="-110" r="8"/><circle cx="22" cy="-140" r="8"/><circle cx="34" cy="-62" r="8"/><circle cx="-12" cy="-54" r="8"/><circle cx="-44" cy="-44" r="7"/></g><path d="M0 -416Q-62 -414 -60 -346Q-62 -282 -70 -240Q0 -196 70 -240Q62 -282 60 -346Q62 -414 0 -416Z" fill="#7a4bd6"/>{face(-350,43)}<path d="M-45 -362Q-32 -402 0 -402Q32 -402 45 -362Q0 -386 -45 -362Z" fill="#6238cf"/></g>'''
    boy=f'''<g transform="translate(494 1652)"><path d="M-26 -84H26L23 0H4L0 -56L-4 0H-23Z" fill="#33363c"/><path d="M-30 0Q-16 -12 -2 0ZM2 0Q16 -12 30 0Z" fill="#c92a2a"/>{arm(-30,-164,-26,-190,'#ff8a3c',21)}{arm(30,-164,44,-92,'#ff8a3c',21)}<path d="M-40 -158Q-38 -184 -12 -186H12Q38 -184 40 -158L35 -72H-35Z" fill="#ff8a3c"/><path d="M-38 -128H38" stroke="#fff" stroke-width="10"/><rect x="-10" y="-198" width="20" height="18" fill="{SK}"/>{face(-228,39)}<path d="M-40 -232Q-44 -274 0 -274Q44 -274 40 -232Q22 -254 -6 -250Q-28 -250 -40 -232Z" fill="{SH}"/></g>'''
    girl=f'''<g transform="translate(588 1652)"><path d="M-24 0Q-12 -11 -1 0ZM1 0Q12 -11 24 0Z" fill="#7a4bd6"/>{arm(-26,-140,-42,-94,'#2aa58a',19)}{arm(26,-140,28,-172,'#2aa58a',19)}<path d="M-34 -138Q-30 -160 0 -160Q30 -160 34 -138L48 -8H-48Z" fill="#2aa58a"/><path d="M-46 -26H46" stroke="#ffd34d" stroke-width="8"/><path d="M0 -240Q-46 -238 -44 -192Q-45 -150 -50 -126Q0 -98 50 -126Q45 -150 44 -192Q46 -238 0 -240Z" fill="#ffd34d"/>{face(-194,33)}</g>'''
    return dad+mum+boy+girl
def art(d):
    random.seed(7)
    sky=('#1f78d1','#7cc0ef','#ffe9bd') if d else ('#070d2b','#1b2a63','#4a4a8f')
    h1,h2,h3,g=('#8fc7a6','#4fa873','#3c945f','#63b86b') if d else ('#2c3a72','#1f4a5c','#1a4350','#23594f')
    top='<circle cx="800" cy="640" r="190" fill="#fff" opacity=".12"/><circle cx="800" cy="640" r="142" fill="#fff" opacity=".18"/><circle cx="800" cy="640" r="98" fill="#ffd34d"/>' if d else ''.join(f'<circle cx="{random.randint(20,1060)}" cy="{random.randint(40,1000)}" r="{random.choice([2,3,3,5])}" fill="#fff" opacity="{random.choice([.4,.6,.9])}"/>' for _ in range(90))+'<circle cx="800" cy="640" r="170" fill="#fff" opacity=".06"/><path d="M836 548a98 98 0 1 0 60 128a80 80 0 0 1 -60 -128Z" fill="#ffe9a8"/>'
    cl=lambda x,y,s,o:f'<path transform="translate({x} {y}) scale({s})" d="M0 0a46 46 0 0 1 8-91a72 72 0 0 1 136-18a58 58 0 0 1 84 40a36 36 0 0 1 2 69Z" fill="#fff" opacity="{o}"/>'
    o=(.92,.75,.6) if d else (.1,.08,.07)
    fl=''.join(f'<circle cx="{x}" cy="{y}" r="9" fill="{c}"/><circle cx="{x}" cy="{y}" r="4" fill="#fff"/>' for x,y,c in[(random.randint(20,1060),random.randint(1700,2600),random.choice(['#ffd34d','#ff94b8','#fff','#ff8a3c'])) for _ in range(46)] if abs(x-540)>150+(y-1640)*.22)
    lamp='' if d else '<ellipse cx="318" cy="1398" rx="330" ry="90" fill="#ffd77a" opacity=".10"/>'
    return f'''<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 220 1080 2400" width="1080" height="2400"><defs><linearGradient id="s" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{sky[0]}"/><stop offset=".62" stop-color="{sky[1]}"/><stop offset="1" stop-color="{sky[2]}"/></linearGradient><linearGradient id="g" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{g}"/><stop offset="1" stop-color="{h3}"/></linearGradient></defs>
<rect width="1080" height="1400" fill="url(#s)"/>{top}{cl(90,720,1.15,o[0])}{cl(690,860,.8,o[1])}{cl(420,940,.62,o[2])}
<path d="M0 1230Q170 1040 360 1180Q560 1010 760 1160Q930 1070 1080 1190V1500H0Z" fill="{h1}"/><path d="M0 1330Q270 1190 560 1300Q820 1210 1080 1310V1560H0Z" fill="{h2}"/>
{palm(70,1400,1.05,d)}{palm(604,1390,.86,d)}{palm(1040,1400,.95,d)}{mosque(d)}{house(d)}{lamp}
<path d="M0 1388Q540 1320 1080 1388V2700H0Z" fill="url(#g)"/><path d="M286 1362Q330 1450 420 1560Q470 1640 430 1800Q380 2060 270 2700H860Q720 2060 640 1800Q600 1620 520 1520Q420 1430 366 1358Z" fill="{'#f3dcae' if d else '#6f6a78'}" opacity=".75"/>{fl}
<ellipse cx="540" cy="1650" rx="270" ry="22" fill="#000" opacity=".16"/>{family()}</svg>'''
with sync_playwright() as p:
    b=p.chromium.launch();g=b.new_page(viewport={'width':1080,'height':2400})
    for n,d in(('day',1),('night',0)):
        g.set_content('<style>body{margin:0}svg{display:block}</style>'+art(d));im=Image.open(io.BytesIO(g.screenshot())).convert('RGB')
        im.save(f'{OUT}lock_{n}.webp',quality=86,method=6)
