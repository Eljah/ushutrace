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
const {n,across:m,step,epochs,snapshots}=JSON.parse(read('data/meta.json'));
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
