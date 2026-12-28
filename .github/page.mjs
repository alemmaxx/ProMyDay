// talks to the page inside the app (debug build only)
import { execSync } from 'node:child_process'
import { readFileSync, existsSync } from 'node:fs'
const sh = c => execSync(c).toString().trim(), P = 'com.promyday.app'
const pid = sh(`adb shell pidof ${P}`); sh(`adb forward tcp:9333 localabstract:webview_devtools_remote_${pid}`)
const t = (await (await fetch('http://127.0.0.1:9333/json')).json()).find(x => x.type == 'page')
const ws = new WebSocket(t.webSocketDebuggerUrl); await new Promise(r => ws.onopen = r)
let n = 0; const w = {}; ws.onmessage = m => { const d = JSON.parse(m.data); w[d.id]?.(d) }
const run = e => new Promise((ok, no) => { const i = ++n; w[i] = d => d.result?.exceptionDetails ? no(new Error(JSON.stringify(d.result.exceptionDetails).slice(0, 600))) : ok(d.result?.result?.value); ws.send(JSON.stringify({ id: i, method: 'Runtime.evaluate', params: { expression: `(async()=>{const $=q=>document.querySelector(q),z=ms=>new Promise(r=>setTimeout(r,ms)),tap=q=>$(q).click(),put=(q,v)=>{$(q).value=v;$(q).dispatchEvent(new Event('change',{bubbles:true}))};${e}})()`, awaitPromise: true, returnByValue: true } })) })
const step = {
  first: async () => { const r = await run(`return {dlg:$('#zdlg').open,zones:$('#zZ').options.length,loc:$('#zL').options.length,ua:navigator.userAgent.match(/Chrome\\/\\d+/)[0],font:document.fonts.size,crypto:!!crypto.subtle}`); console.log(JSON.stringify(r)); if (r.dlg && r.zones > 50 && r.crypto) console.log('FIRST OK') },
  setup: async () => { const r = await run(`for(const q of ['j:l','nk:1','an:1'])tap('[data-a=zq][data-id="'+q+'"]');tap('#zgo');for(let i=0;i<60&&$('#zdlg').open&&$('#zm').hidden;i++)await z(500);const gps=!$('#zdlg').open;if(!gps){put('#zZ','SGR01');const o=[...$('#zL').options].find(o=>/petaling/i.test(o.text));if(o)$('#zL').value=o.value;tap('#zgo')}await z(3500);return {gps,why:$('#zs').textContent,place:JSON.parse(localStorage.proharian1).lk,title:$('#pt').textContent,strip:$('#strip').innerText.replace(/\\n/g,' '),wx:$('#wx').getAttribute('aria-label')+' '+$('#wx').innerText,src:$('#src').textContent,num:$('#num').textContent}`)
    console.log(JSON.stringify(r)); if (r.gps && /Petaling/.test(r.place)) console.log('PLACE OK'); if (/5:|6:/.test(r.strip) && /SGR01/.test(r.src)) console.log('PRAYER OK') },
  home: async () => { await run(`document.querySelectorAll('dialog[open]').forEach(d=>d.close())`) },
  alarm: async () => { const r = await run(`document.querySelectorAll('dialog[open]').forEach(d=>d.close());const D=m=>{const d=new Date(Date.now()+m*6e4),p=x=>String(x).padStart(2,'0');return [d.getFullYear()+'-'+p(d.getMonth()+1)+'-'+p(d.getDate()),p(d.getHours())+':'+p(d.getMinutes())]};
      for(const [m,t,l] of [[2,'Uji alarm kuat',2],[3,'Uji peringatan',1],[600,'Alarm esok',2],[60,'Uji widget',1]]){tap('#tabs [data-id=saya]');await z(200);tap('#pf button');put('#iT',t);tap('#jS');const[a,b]=D(m);put('#iD',a);put('#iM',b);tap('[data-l="'+l+'"]');tap('#f .go');await z(200);tap('#px');await z(200)}
      await z(1500);return {items:$('#tabs [data-id=saya]').innerText.replace(/\\n/g,' '),st:Native.status()}`); console.log(JSON.stringify(r)) },
  done: async () => { const r = await run(`const s=JSON.parse(localStorage.proharian1);return s.it.map(x=>[x.t,x.done.length])`); console.log(JSON.stringify(r)); const d = Object.fromEntries(r); if (d['Uji peringatan'] == 1 && r.some(x => x[0] != 'Uji peringatan' && x[1] == 1)) console.log('DONE OK') },
  lost: async () => { const b = f => readFileSync('.github/' + f).toString('base64')
    const r = await run(`document.querySelectorAll('dialog[open]').forEach(d=>d.close());const put2=(b)=>{const u=Uint8Array.from(atob(b),c=>c.charCodeAt(0)),d=new DataTransfer();d.items.add(new File([u],'n.jpg',{type:'image/jpeg'}));$('#cF').files=d.files;$('#cF').dispatchEvent(new Event('change',{bubbles:true}))};HTMLInputElement.prototype.click=function(){};
      tap('#tabs [data-id=cari]');await z(300);tap('[data-a=lfn]');put2('${b('cup.jpg')}');for(let i=0;i<50&&!/Pilih|Taip/.test($('#cS')?.textContent||'');i++)await z(500);const name=$('#ln').value,sug=[...document.querySelectorAll('#cL button')].map(x=>x.textContent);if(!name)$('#ln').value='Barang ujian';tap('[data-a=lfp][data-id=Dapur]');tap('#ef .go');await z(1500);
      const list=$('#pb').innerText.replace(/\\n/g,' ').slice(0,90),th=$('.lf .th').style.backgroundImage.slice(0,20);tap('#px');await z(200);tap('#dock [data-id=beli]');await z(200);tap('[data-a=scn]');put2('${b('note.jpg')}');for(let i=0;i<50&&!$('.sb');i++)await z(500);const scan=[...document.querySelectorAll('.sb')].map(x=>x.value);document.querySelectorAll('dialog[open]').forEach(d=>d.close());return {name,sug,list,th,scan}`)
    console.log(JSON.stringify(r)); if (/data:image/.test(r.th) && r.name) console.log('ITEM OK'); if (r.scan.length > 1) console.log('SCAN OK') },
  backup: async () => { const r = await run(`document.querySelectorAll('dialog[open]').forEach(d=>d.close());tap('#dock [data-id=lagi]');await z(200);tap('#sub [data-id=backup]');await z(200);tap('[data-a=bauto]');await z(500);put('#bp0','backup-ku-1');put('#bp1','backup-ku-1');tap('#ef .go');return 1`); console.log('backup asked', r) },
  backup2: async () => console.log(JSON.stringify(await run(`return {abk:JSON.parse(localStorage.proharian1).abk,txt:$('#pb').innerText.replace(/\\n/g,' ').slice(0,90),found:Native.found().slice(0,30)}`))),
  change: async () => { await run(`document.querySelectorAll('dialog[open]').forEach(d=>d.close());tap('#dock [data-id=beli]');await z(200);tap('#pb .chips button')`) },
  bio: async () => console.log('finger', JSON.stringify(await run(`document.querySelectorAll('dialog[open]').forEach(d=>d.close());const can=Native.bioCan();tap('#dock [data-id=lagi]');await z(200);tap('#sub [data-id=simpan]');await z(200);if(!can)return {can};tap('[data-a=vbt]');await z(300);put('#v1','ujian-utama');tap('#sgo');await z(3000);return {can}`))),
  bio2: async () => console.log('finger kept', await run(`const h=Native.bioHas();if(h){tap('[data-a=vopen]')}return h`)),
  bio3: async () => { const r = await run(`for(let i=0;i<20&&!$('#sf dl');i++)await z(500);return $('#sf dl')?.innerText.replace(/\\n/g,' ')||''`); console.log(r); if (/Ayam2580/.test(r)) console.log('FINGER OK') },
  ocr: async () => { const b = existsSync('.github/note.jpg') ? readFileSync('.github/note.jpg').toString('base64') : ''
    const r = await run(`document.querySelectorAll('dialog[open]').forEach(d=>d.close());tap('#dock [data-id=lagi]');await z(200);tap('#sub [data-id=simpan]');await z(200);tap('[data-a=vnew]');put('#v1','ujian-utama');put('#v2','ujian-utama');tap('#sgo');for(let i=0;i<60&&!$('[data-a=vscn]');i++)await z(500);
      tap('[data-a=vscn]');put('#v1','ujian-utama');tap('#sgo');for(let i=0;i<60&&!$('#vF');i++)await z(500);
      const u=Uint8Array.from(atob('${b}'),c=>c.charCodeAt(0)),f=new File([u],'n.jpg',{type:'image/jpeg'}),d=new DataTransfer();d.items.add(f);$('#vF').files=d.files;$('#vF').dispatchEvent(new Event('change',{bubbles:true}));for(let i=0;i<60&&!$('.vr');i++)await z(500);
      const rows=[...document.querySelectorAll('.vr')].map(e=>[...e.children].map(x=>x.value));tap('#sgo');await z(2500);return {rows,list:$('#pb').innerText.replace(/\\n/g,' ').slice(0,200)}`)
    console.log(JSON.stringify(r)); if (JSON.stringify(r.rows).includes('Ayam2580') && /Gambar nota/.test(r.list)) console.log('OCR OK') },
}
try { await step[process.argv[2]]() } catch (e) { console.log(process.argv[2], 'FAILED', e.message) }
ws.close(); process.exit(0)
