// Exercise the deployed binary layout after copying the web resources.
'use strict';
const {readFileSync} = require('node:fs');
const {join} = require('node:path');
const assert = require('node:assert/strict');
const root = process.argv[2];
const read = (path, size) => {
  const buf=readFileSync(join(root,path));
  if (size!==undefined) assert.equal(buf.length,size,path);
  return buf;
};
const {n,across:m,step,epochs,snapshots,start:launch,structures}=JSON.parse(read('data/meta.json'));
assert.equal(n,28052);
assert.equal(m,17);
assert.deepEqual(snapshots,[0,1,6,48,96,144]);
assert.equal(epochs,snapshots.at(-1));
const geo=read('data/river.bin',n*44), methods=read('flow/scour.bin',n*28);
const field=e=>read('flow/e'+e+'.bin',n*m*8);
const surface=e=>read('flow/z'+e+'.bin',n*12);
const initial=field(0),z0=surface(0);
const at=(i,j)=>geo.readFloatLE(i*44+j*4);
const count=[0,0,0,0,0];
for (let i=0;i<n;i++){
  const s=at(i,10);
  assert.ok(i===n-1 ? s>at(i-1,10)&&s<=step*i : s===step*i);
  const code=methods.readFloatLE(i*28+4);
  assert.ok(Number.isInteger(code)&&code>=0&&code<=4);
  count[code]++;
  if (code>=1&&code<=3) {
    for (let j=2;j<=6;j++) assert.ok(methods.readFloatLE(i*28+4*j)>0);
    const centre=Math.round(methods.readFloatLE(i*28+24)/step);
    assert.equal(methods.readFloatLE(centre*28+4),code);
  }
}
assert.ok(count.every(c=>c>0));
console.log('Sections by initial model',count);
for (const epoch of snapshots){
  const f=field(epoch),z=surface(epoch);
  let deepest=0,station=0,strip=0,dry=0;
  for (let i=0;i<n;i++){
    const water=z.readFloatLE(i*12),left=z.readFloatLE(i*12+4),right=z.readFloatLE(i*12+8);
    assert.ok(left>=0&&right>=0&&Number.isFinite(left+right+water));
    let flow=0, rounding=1e-5;
    for(let j=0;j<m;j++){
      const p=8*(i*m+j);
      const h=f.readInt16LE(p)/1000,u=f.readInt16LE(p+2)/1000,dz=f.readInt16LE(p+6)/1000;
      const w=at(i,2)/m+(j===0?left:j===m-1?right:0);
      assert.ok(h>=0&&u>=0);
      if (epoch===0) assert.equal(dz,0);
      const bed=z0.readFloatLE(i*12)-initial.readInt16LE(p)/1000+dz;
      // Three mm-quantised terms plus float32 surfaces.
      assert.ok(Math.abs(Math.max(0,water-bed)-h)<.00155,'Bed mismatch '+epoch+' '+i+' '+j);
      flow+=w*h*u;
      rounding+=w*(.0005*(h+u)+.00000025);
      if (h===0) dry++;
      if (h>deepest){deepest=h;station=at(i,10);strip=j+1;}
    }
    assert.ok(Math.abs(flow-at(i,7))<=rounding,'Discharge mismatch '+epoch+' '+i);
  }
  console.log({epoch,deepest,station,strip,dry});
}

// The combined grid replaces the short Yushut endpoint with the next full
// five-metre station. The Ilet reuses the file labels, but its time unit
// is days and the final (game) frame has no suffix.
const ilet=JSON.parse(read('data/ilet-meta.json')), split=n-1, total=split+ilet.n;
assert.equal(total,29888);
assert.ok(Math.abs(ilet.mouth-at(split,10))<.01);
assert.deepEqual(ilet.days,[0,1,5,17,20,23]);
assert.equal(ilet.stages.length,snapshots.length);
assert.ok(ilet.stages.every(q=>Number.isFinite(q)&&q>ilet.entrance)&&ilet.entrance>0);
assert.ok(ilet.stages.slice(0,4).every(q=>q===ilet.stages[0]));
assert.ok(ilet.stages[3]>ilet.stages[4]&&ilet.stages[4]>ilet.stages[5]);
assert.equal(ilet.stages.at(-1),ilet.discharge);
const tail=read('data/ilet-geo.bin',ilet.n*44);
const col=(k,j)=>tail.readFloatLE(k*44+j*4);
const scores=read('data/ilet-water.bin',2*ilet.n*m);
let previous=at(split-1,10),spring=0,summer=0;
for(let k=0;k<ilet.n;k++){
  const s=col(k,10);
  assert.ok(s>previous&&s-previous<=step,'Ilet station '+k);
  assert.ok(Math.abs(s-(k===ilet.n-1?ilet.mouth+ilet.length:step*(split+k)))<.01);
  previous=s;
  assert.equal(col(k,8),5);
  assert.ok(col(k,2)>0&&col(k,7)>0);
  const deck=ilet.structures.some(site=>Math.abs(s-site.s)<=10);
  for(let j=0;j<m;j++){
    const a=scores[k*m+j],b=scores[(ilet.n+k)*m+j];
    if(deck){assert.equal(a,255);assert.equal(b,255);}
    else if(a!==255&&b!==255){spring+=a;summer+=b;}
  }
}
assert.ok(spring>summer&&summer>0,'Ilet seasonal observations missing or reversed');

let first,firstZ,firstBars,last;
for(const [index,epoch] of snapshots.entries()){
  const suffix=epoch===epochs?'':epoch,day=ilet.days[index],stage=ilet.stages[index];
  const f=read('data/ilet-e'+suffix+'.bin',ilet.n*m*8);
  const z=read('data/ilet-z'+suffix+'.bin',ilet.n*12);
  if(index===0){first=f;firstZ=z;}
  else assert.ok(!last.equals(f),'Duplicate Ilet field at day '+day);
  last=f;
  let bars=0,islands=0,scour=0,deposit=0;
  for(let k=0;k<ilet.n;k++){
    const s=col(k,10),width=col(k,2)/m,water=z.readFloatLE(k*12);
    const t=Math.min(1,Math.max(0,(s-ilet.mouth)/65));
    const q=ilet.entrance+(stage-ilet.entrance)*t*t*(3-2*t);
    assert.ok(Number.isFinite(water));
    assert.equal(z.readFloatLE(k*12+4),0);
    assert.equal(z.readFloatLE(k*12+8),0);
    if(epoch===epochs){
      assert.equal(water,col(k,6));
      assert.ok(Math.abs(q-col(k,7))<1e-5);
    }
    let flow=0,rounding=1e-5;
    for(let j=0;j<m;j++){
      const p=8*(k*m+j),h=f.readInt16LE(p)/1000,u=f.readInt16LE(p+2)/1000;
      const start=first.readInt16LE(p)/1000,dz=f.readInt16LE(p+6)/1000;
      assert.equal(h===0,start===0,'Ilet island mask '+s+' '+j);
      if(day===0||h===0)assert.equal(dz,0);
      if(dz<0)scour++;
      if(dz>0)deposit++;
      if(h>0){
        assert.ok(u>=0);
        flow+=width*h*u;
        // A wet film thinner than 0.5 mm is encoded as +1 mm to reserve
        // zero for islands. Only the along-flow velocity transports volume.
        const dh=h===.001?.001:.0005;
        rounding+=width*(dh*u+.0005*(h+dh));
      }else{
        assert.equal(u,0);
        assert.equal(f.readInt16LE(p+4),0);
        if(h===0)islands++;else bars++;
      }
      // Outside the confluence blend the two signed depths may round by
      // 1 mm near zero, bed change by 0.5 mm, plus float32 surfaces.
      if(t===1&&h!==0){
        const shift=water-firstZ.readFloatLE(k*12)+start-h-dz;
        assert.ok(Math.abs(shift)<.00251,'Ilet bed mismatch on day '+day+' at '+s+' strip '+(j+1));
      }
    }
    assert.ok(Math.abs(flow-q)<=rounding,'Ilet discharge mismatch on day '+day+' at '+s);
  }
  assert.ok(islands>0);
  if(day===0)firstBars=bars;
  if(epoch===epochs)assert.ok(bars>firstBars&&scour>0&&deposit>0);
  console.log({day,stage,bars,islands,scour,deposit});
}
assert.equal(ilet.structures.length,2);
for(const site of ilet.structures){
  assert.equal(site.type,'bridge');
  assert.ok(site.i>=split&&site.i<total&&Math.abs(col(site.i-split,10)-site.s)<=step/2);
  assert.ok(site.diameter>0&&site.centres.length&&site.centres.every(c=>c>0&&c<1));
}
assert.equal(ilet.structures[1].i,total-1);
assert.ok(ilet.inlet.length>1&&ilet.inlet.every(([lon,lat,w])=>Number.isFinite(lon+lat)&&w>0));

// The game overlay begins at the actual launch, not at either the bridge
// centre or the first station of the complete hydrological survey.
const route=read('data/journey.bin'),word=k=>route.readInt16LE(k*2);
const from=word(2),rows=word(3),stride=word(6),shallow=word(7);
assert.deepEqual(Array.from({length:12},(_,k)=>word(k)),
  [0x524a,1,from,total-from,step,m,28,480,0,0,0,0]);
assert.equal(from*step,launch);
assert.equal(route.length,2*(12+rows*stride));
const game=(i,k)=>word(12+(i-from)*stride+k);
const high=field(epochs),highZ=surface(epochs);
const shoals=[0,0],sand=[0,0],meadows=[0,0];
let permanent=0;
for(let i=from;i<total;i++){
  const side=i<split?0:1,rise=game(i,27);
  if(i>=split)assert.equal(rise,0);
  else if(i>from)assert.ok(rise<=game(i-1,27),'Recession reversed at '+i);
  for(let j=0;j<m;j++){
    const h=game(i,j);
    if(i>=split){
      // The last Ilet frame is already at the playable stage. Preserve
      // each permanent island as zero, distinct from negative bare sand.
      assert.equal(h,last.readInt16LE(8*((i-split)*m+j)));
    }else{
      const p=8*(i*m+j),wet=high.readInt16LE(p);
      // Where the atlas clips depth at zero, reconstruct the elevation
      // from the initial profile and the signed bed change, in mm.
      const depth=wet || initial.readInt16LE(p)-high.readInt16LE(p+6)
        +1000*(highZ.readFloatLE(i*12)-z0.readFloatLE(i*12));
      assert.ok(h!==0&&Math.abs(h-depth-rise)<(wet?1.01:2.51),'Journey depth '+i+' '+j);
    }
    if(h===0)permanent++;
    else if(h<0)sand[side]++;
    else if(h<shallow)shoals[side]++;
  }
  for(let bank=0;bank<2;bank++){
    const edge=game(i,17+bank),beach=game(i,19+bank),tint=game(i,21+bank);
    const cover=game(i,23+bank),bar=game(i,25+bank);
    assert.ok(edge>0&&beach>=0&&bar>=0&&tint>=0&&tint<=1000&&cover>=0&&cover<=1000);
    assert.equal(beach>0,tint>0);
    if(cover>0&&(i===from||game(i-1,23+bank)===0))meadows[bank]++;
  }
  assert.ok(game(i,25)+game(i,26)<game(i,17)+game(i,18),'Channel closed at '+i);
}
assert.ok(game(from,27)>0&&game(split-1,27)===-180);
assert.ok(permanent>0&&sand.every(Boolean)&&shoals.every(Boolean)&&meadows.every(Boolean));
const coverAt=s=>[game(s/step,23),game(s/step,24)];
assert.deepEqual(coverAt(launch),[1000,0]);
assert.deepEqual(coverAt(98725),[0,0]);
assert.deepEqual(coverAt(114310),[0,1000]);
assert.deepEqual(coverAt(120010),[1000,1000]);
// The hydraulic cross section stops at the normal banks. The atlas adds
// the flooded forest only from the game shoreline, including both margins.
const rail=structures.find(s=>s.osm===760696351).i;
for(const [bank,flood] of [36,22].entries()){
  for(const [i,expected] of [[rail,flood],[rail-30,0],[rail+30,0]]){
    const normal=at(i,2)/2+highZ.readFloatLE(i*12+4+4*bank);
    assert.ok(Math.abs(game(i,17+bank)/100-normal-expected)<.01,'Flood extent '+i+' '+bank);
  }
}
const sites={};
require('node:vm').runInNewContext(read('journey-sites.js').toString(),{window:sites});
const {camps,cliffs}=sites.USHU_SITES;
const mill=structures.find(s=>s.type==='mill').s;
assert.ok(camps.some(([s,b])=>b===-1&&Math.abs(s-105738)<15));
assert.ok(camps.some(([s])=>Math.abs(s-mill-1000)<25));
assert.ok(cliffs.some(([a,b,side,h])=>a<=121695&&b>=121695&&side===1&&h>=18));
for(const [s,side] of camps)assert.ok(s>=launch&&s<ilet.mouth&&s%step===0&&Math.abs(side)===1);
for(const [lo,hi,side,h,s] of cliffs)
  assert.ok(launch<=lo&&lo<=s&&s<=hi&&hi<ilet.mouth&&s%step===0&&Math.abs(side)===1&&h>0);
assert.ok(game(140500/step,26)>game(140500/step,18)); // right bar crosses the axis
assert.ok(game(141705/step,25)>3000&&game(141705/step,26)===0);
console.log({launch,rows,shoals,sand,permanent,meadows});
console.log({total,ilet:ilet.n,finish:ilet.mouth+ilet.length});
