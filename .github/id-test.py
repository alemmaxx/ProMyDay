# Two "phones" (browser pages) send to each other through the real server: text, a photo, a two-sided photo, and the "arrived" mark. Both IDs are deleted at the end.
import http.server, threading, functools, os, shutil, time, json, sys
from playwright.sync_api import sync_playwright
d = '/tmp/site'; shutil.copytree('web', d, dirs_exist_ok=True)
h = open('index.html', encoding='utf-8').read(); assert h.count('const nst=()=>') == 1
open(d + '/index.html', 'w', encoding='utf-8').write(h.replace('const nst=()=>', 'window.__e=q=>eval(q);const nst=()=>'))
class H(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *a): pass
threading.Thread(target=http.server.ThreadingHTTPServer(('127.0.0.1', 8124), functools.partial(H, directory=d)).serve_forever, daemon=True).start()
ok = True; er = []
def say(n, good, *x):
    global ok; ok &= bool(good); print('OK  ' if good else 'BAD ', n, *x, flush=True)
with sync_playwright() as p:
    b = p.chromium.launch(channel='chrome')
    def new(n):
        g = b.new_context(viewport={'width': 360, 'height': 765}, timezone_id='Asia/Kuala_Lumpur').new_page(); g.on('pageerror', lambda e: er.append(str(e))); g.set_default_timeout(30000)
        g.goto('http://127.0.0.1:8124/'); g.wait_for_timeout(1500); g.evaluate("__e(\"document.querySelectorAll('dialog[open]').forEach(d=>d.close());S.pf??={j:'l',nk:1,an:1};save();draw()\")"); g.evaluate("n=>__e('idN')(n)", n)
        return g, g.evaluate("__e('ME.i')")
    a, ai = new('Uji A'); z, zi = new('Uji Z')
    try:
        a.evaluate("i=>{__e('kgA')(i,'Z');__e('save()')}", zi); z.evaluate("i=>{__e('kgA')(i,'A').a=1;__e('save()')}", ai)
        for g in (a, z): g.evaluate("__e('esO()')")
        time.sleep(4); say('live line open', all(g.evaluate("__e('!!esS&&esS.readyState==1')") for g in (a, z)))
        def go(n, js, there):
            t = time.time(); a.evaluate(js, zi); s = time.time() - t; z.wait_for_function(there, timeout=40000); r = time.time() - t
            a.wait_for_function("__e('S.hs[0].st')==2", timeout=40000); say(n, r < 15, f'sent {s:.1f}s, on the other phone {r:.1f}s, arrived mark {time.time() - t:.1f}s')
        go('text', "async i=>{const d=await __e('shE')([{c:'s',b:{t:'Susu'},f:[['Kuantiti','2',{q:2}]]}]);await __e('hsT')(i,d,'Susu')}", "__e('S.sh.some(x=>x.t==\"Susu\")')")
        pic = "const mk=async t=>{const c=document.createElement('canvas');c.width=1280;c.height=807;const x=c.getContext('2d'),I=x.createImageData(1280,807);for(let i=0;i<I.data.length;i+=4){const v=120+Math.random()*50;I.data[i]=v;I.data[i+1]=v+20;I.data[i+2]=v+40;I.data[i+3]=255}x.putImageData(I,0,0);x.font='90px sans-serif';x.fillText(t,80,300);return c.toDataURL('image/jpeg',.82)};"
        for n, k in (('Roadtax', 1), ('Lesen', 2)):
            go(f'photo x{k}', f"async i=>{{{pic}const L=[];for(let j=0;j<{k};j++)L.push(await mk('{n}'+j));await __e('gbSd')({{id:Date.now(),k:'saya',n:'{n}',z:0}},L,i)}}", f"__e('(S.gb||[]).some(x=>x.n==\"{n}\")')")
            u = z.evaluate("async()=>{const x=__e('S.gb.at(-1)'),c=await __e('ph')('get',x.id);return [c.img.length,(c.img2||'').length]}"); say('stored', u[0] > 1000 and (u[1] > 1000) == (k == 2), u)
        left = z.evaluate("async()=>JSON.stringify(await __e('rq')(await __e('nu')('m/'+__e('ME.i'))))"); time.sleep(3)
        left = z.evaluate("async()=>JSON.stringify(await __e('rq')(await __e('nu')('m/'+__e('ME.i'))))"); say('nothing left on the server', left == 'null', left[:80])
        # partner link: one stock and shopping list on both phones
        a.evaluate("__e(\"S.stk=[{id:'s1',n:'Beras',q:3,u:'kg',m:1,c:'dapur'}];S.sh=[{id:5,t:'Roti',q:1}];save()\")"); z.evaluate("__e(\"S.stk=[{id:'s2',n:'Gula',q:1,u:'kg',m:0,c:'dapur'},{id:'s3',n:'beras',q:9,u:'kg',m:1,c:'dapur'}];S.sh=[];save()\")")
        for g in (a, z): g.evaluate("__e('esO()')")
        t = time.time(); a.evaluate("async i=>{await __e('paS')(i,'ask');__e('S').par={i,n:'Z',s:0};__e('save()')}", zi); z.wait_for_function("__e('S.par?.s')==2", timeout=40000); z.evaluate("async()=>{const i=__e('S.par.i');__e('paN()');await __e('paS')(i,'ok')}")
        L = "__e(\"[S.stk.map(x=>x.n.toLowerCase()+x.q).sort()+'',S.sh.map(x=>x.t+x.q).sort()+'']+''\")"; want = lambda: a.evaluate(L) == z.evaluate(L)
        a.wait_for_function("__e('S.stk.length')==2", timeout=40000); z.wait_for_function("__e('S.stk.length')==2&&__e('S.sh.length')==1", timeout=40000); time.sleep(6); say('linked', want(), f'{time.time() - t - 6:.1f}s', a.evaluate(L))
        t = time.time(); z.evaluate("__e(\"S.stk.find(x=>x.n=='Gula').q=0;save()\")"); a.wait_for_function("__e(\"S.stk.find(x=>x.n=='Gula').q\")===0", timeout=40000); say('change shows on the other phone', True, f'{time.time() - t:.1f}s')
        t = time.time(); a.evaluate("__e(\"S.sh=[];save()\")"); z.wait_for_function("__e('S.sh.length')==0", timeout=40000); time.sleep(4); say('removal too', want(), f'{time.time() - t - 4:.1f}s')
        print('month counter:', z.evaluate("async()=>{try{const g=async()=>__e('rq')(await __e('nu')('q/'+__e('qtM()'))),x=await g();await __e('qtF()');return [x,await g()].join(' -> ')+' KB'}catch(e){return 'not on yet (server rules) '+JSON.stringify(e)}}"), flush=True)
    finally:
        for g in (a, z): print('delete', g.evaluate("async()=>{try{await __e('rq')(await __e('nu')('m/'+__e('ME.i')),'DELETE');await __e('rq')(await __e('nu')('u/'+__e('ME.i')),'DELETE');return 'ok'}catch(e){return JSON.stringify(e)}}"), flush=True)
say('page errors', not er, er[:3]); sys.exit(0 if ok else 1)
