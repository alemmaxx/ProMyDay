// builds web/senaman.json from senaman.txt: node tools/senaman.js
const fs=require('fs'),O=[];let C,X,n=0;
for(const l of fs.readFileSync(__dirname+'/senaman.txt','utf8').split('\n')){if(!l||l.startsWith('# '))continue;const p=l.slice(1).split('|');
if(l[0]=='#')O.push(C={n:p,s:[]});else if(l[0]=='@'){if(p.length!=7||!/^[\w-]{11}$/.test(p[5])||!/^[123]$/.test(p[4]))throw l;C.s.push(X={i:p[5],n:p.slice(0,2),d:p.slice(2,4),l:+p[4],q:p[6],p:[]});n++}
else if(l[0]=='-'){if(p.length!=2)throw l;X.p.push(p)}else if(l[0]=='!')X.w=p;else throw l}
if(new Set(O.flatMap(c=>c.s.map(x=>x.i))).size!=n)throw 'same video';fs.writeFileSync(__dirname+'/../web/senaman.json',JSON.stringify(O));console.log(O.length,n,fs.statSync(__dirname+'/../web/senaman.json').size);
