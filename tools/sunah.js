// builds web/sunah.json from sunah.txt: node tools/sunah.js
const fs=require('fs'),B={b:'Bukhari',m:'Muslim',d:'Abu Daud',t:'Tirmizi',n:"Nasa'i",i:'Ibnu Majah'},O=[];let C,Q,n=0;
for(const l of fs.readFileSync(__dirname+'/sunah.txt','utf8').split('\n')){if(l.startsWith('# ')||!l)continue;const p=l.slice(1).split('|');if(l[0]=='#')O.push(C={n:p,s:[]});else if(l[0]=='@'){const r=l.slice(1).split('|').slice(4).join('|').split(';').map(x=>B[x[0]]+' '+x.match(/^\w(\d+)=/)[1]).join(', ');if(p.slice(0,4).some(x=>!x))throw l;C.s.push(Q=[...p.slice(0,4),r]);n++}else if(l[0]=='>'){if(p.length!=4)throw l;Q.push(p)}else throw l}
fs.writeFileSync(__dirname+'/../web/sunah.json',JSON.stringify(O));console.log(O.length,n,fs.statSync(__dirname+'/../web/sunah.json').size);
