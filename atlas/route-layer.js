'use strict';
// JourneyAtlas exports the sailing stage for each station. Keep it independent
// of the hydraulic time series used by the profiles, the CSV and the colour ramp.
window.ushut.routeLayer=function(raw,{meta,n,m,split,dist,edge,centreOffset,fmt,lang,tr,rail}){
  const $=id=>document.getElementById(id), first=raw[2], shoal=raw[7], stride=raw[6];
  if(raw[0]!==0x524a||raw[1]!==1||first*meta.step!==meta.start||first+raw[3]!==n||
     raw[4]!==meta.step||raw[5]!==m||stride!==m+11||shoal<=0||raw[8]!==0)
    throw Error(tr('Неверная геометрия'));
  const val=(i,k)=>raw[12+(i-first)*stride+k];
  const metres=v=>fmt(v,2)+tr(' м');
  const sideName=side=>tr(side?'Правый берег':'Левый берег');
  const extent=(i,side)=>val(i,17+side)/100;
  const beach=(i,side)=>val(i,19+side)/100;
  const exposed=(i,side)=>val(i,25+side)/100;
  // The measured dimension of a clearing is its length along the bank.
  // Use a symbolic strip across it, with the same feathering as the trees.
  const clearing=(i,side)=>9*val(i,23+side)/1000;
  const bank=(i,side)=>Math.abs(edge(i,side?m:0));
  // JourneyAtlas measures the inundated bank from the centreline. Only the
  // difference from the ordinary bank is new water. Allow for cm rounding.
  const flood=(i,side)=>{
    const excess=extent(i,side)-bank(i,side);
    return i<split&&val(i,27)>0&&excess>.01?excess:0;
  };
  const station=d=>Math.round(d/meta.step);
  const bob=station(105738); // OSM node 7060860293 projected onto the river.
  const {camps,cliffs}=window.USHU_SITES;
  const landings=camps.map(([s,side])=>({i:station(s),side:+(side>0)}));
  const mill=meta.structures.find(s=>s.type==='mill');
  const campMode=i=>i<mill.i?'bob':'mill';
  const escarpments=cliffs.map(([a,b,side,height,peak])=>({
    start:station(a),end:station(b),side:+(side>0),height,i:station(peak)
  }));
  const cliffsAt=[new Map(),new Map()];
  for(const cliff of escarpments)
    for(let i=cliff.start;i<=cliff.end;i++)cliffsAt[cliff.side].set(i,cliff);
  const landingAt=(i,side)=>landings.some(c=>c.side===side&&Math.abs(c.i-i)<=1);
  const bobSite=i=>Math.abs(i-bob)<=3;
  const outer=(i,s)=>extent(i,s)+beach(i,s)+Math.max(clearing(i,s),
      cliffsAt[s].has(i)?4:0,landingAt(i,s)?8:0);
  const cliffLabel=c=>tr('Перепад по SRTM до')+' '+fmt(c.height)+tr(' м');
  const stops={flood:[rail.i],camp:landings.map(c=>c.i),cliff:escarpments.map(c=>c.i)};
  for(const rows of Object.values(stops))rows.sort((a,b)=>a-b);
  const patches=[], places=new Map();
  for(let side=0;side<2;side++){
    let start;
    for(let i=first;i<=n;i++){
      if(i<n&&val(i,23+side)){
        if(start===undefined)start=Math.max(first,i-1);
      }else if(start!==undefined){
        const end=Math.min(n-1,i),mid=start===first?first:Math.floor((start+end)/2);
        const length=Math.round(dist(end)-dist(start))+tr(' м');
        patches.push({start,end,mid,side,length});
        start=undefined;
      }
    }
  }
  patches.sort((a,b)=>a.start-b.start);
  function group(title){
    const el=document.createElement('optgroup');el.label=title;$('structure').append(el);
    return (i,k,label)=>{
      el.append(new Option(fmt(dist(i)/1000,3)+tr(' км · ')+label,i));
      places.set(i,k);
    };
  }
  const landing=group(tr('Места для ночлега'));
  landing(bob,0,tr('Бобровая поляна')+' · OSM');
  for(const {i,side} of landings){
    if(i===bob)continue;
    const name=campMode(i)==='bob'?tr('Бобровая поляна'):tr('Ниже Мельницы');
    landing(i,side?m-1:0,name+' · '+sideName(side));
  }
  const crag=group(tr('Песчаные обрывы'));
  for(const {i,side,height} of escarpments)
    crag(i,side?m-1:0,sideName(side)+' · ≈'+fmt(height)+tr(' м'));
  const meadow=group(tr('Поляны'));
  for(const {mid,side,length} of patches)
    meadow(mid,side?m-1:0,mid===first?tr('Стапель · Мочалище'):sideName(side)+' · '+length);
  const bar=group(tr('Мели и косы'));
  for(const [d,k] of [[137835,16],[138435,6],[138945,0],[141705,8]]){
    const i=Math.round(d/meta.step);
    if([...$('structure').options].some(o=>+o.value===i))continue;
    bar(i,k,val(i,k)<0?tr('Коса'):tr('Песчаная мель'));
  }
  $('putIn').href='../?view=river&lang='+lang;
  $('sandLimit').textContent=metres(shoal/1000);
  function describe(i,k){
    const h=val(i,k);
    if(h<=0)return h===0?tr('Остров'):tr('Коса')+' +'+metres(-h/1000);
    return (h<shoal?tr('Песчаная мель'):tr('Глубина'))+' '+fmt(h/1000,3)+tr(' м');
  }
  function details(i,k,final){
    $('banksKey').hidden=!final;
    const panel=$('gameBanks');
    panel.hidden=!final||!$('routeBanks').checked||i<first;
    if(panel.hidden)return;
    const lines=[tr('В игре')+' · № '+(k+1)+' · '+describe(i,k)];
    let camp=bobSite(i),approach=camp;
    for(const side of [0,1]){
      const items=[],patch=patches.find(p=>p.side===side&&p.start<=i&&i<p.end);
      const wet=flood(i,side),cliff=cliffsAt[side].get(i),landing=landingAt(i,side);
      if(wet)items.push(tr('Затопленный лес')+' +'+fmt(wet)+tr(' м'));
      if(landing){items.push(tr('Чалка'));camp=true;}
      if(cliff)items.push(tr('Обрыв'),cliffLabel(cliff));
      if(wet||cliff||landing)approach=true;
      if(patch)items.push(tr('Поляна')+' '+patch.length);
      if(exposed(i,side))items.push(tr('Коса')+' '+metres(exposed(i,side)));
      if(beach(i,side))items.push(tr('Пляж')+' '+metres(beach(i,side)));
      if(items.length)lines.push([sideName(side),...items].join(' · '));
    }
    $('gameReading').textContent=lines.join('\n');
    $('putIn').hidden=i>=patches[0].end;
    $('bobSite').hidden=!bobSite(i);
    $('approach').hidden=!approach;
    if(approach)$('approach').href='../?view=river&at='+(dist(i)-50)+'&j=8&lang='+lang;
    $('campRace').hidden=!camp;
    if(camp)$('campRace').href='../?view=fleet&mode='+campMode(i)+'&bots=3&lang='+lang;
  }
  function tip(i,k,offset){
    const side=offset<0?0:1,land=Math.abs(offset)-extent(i,side);
    if(land>0){
      const cliff=cliffsAt[side].get(i);
      return sideName(side)+' · '+(landingAt(i,side)?tr('Чалка'):
        cliff?tr('Обрыв')+' · '+cliffLabel(cliff):tr(land>beach(i,side)?'Поляна':'Пляж'));
    }
    if(flood(i,side)>-land)return sideName(side)+' · '+tr('Затопленный лес');
    if(-land<exposed(i,side)&&val(i,k)!==0)return tr('Коса')+' · '+sideName(side);
    return describe(i,k);
  }
  // Use the same 3x3 neighbourhood as GeoRiver.islandHeight. The zero tag
  // denotes a permanent island, not a point on the zero-depth contour.
  function bed(i,k){
    const v=val(i,k);
    if(v!==0)return v;
    let h=-120;
    for(let a=Math.max(split,i-1);a<=Math.min(n-1,i+1);a++)
      for(let b=Math.max(0,k-1);b<=Math.min(m-1,k+1);b++)
        if((a!==i||b!==k)&&val(a,b)===0)h-=70;
    return h;
  }
  function row(i,point){
    const points=[];
    for(let k=0;k<m;k++)points.push([...point(i,centreOffset(i,k)),bed(i,k),val(i,k)===0]);
    // Intersect the outer half-strip at the exported waterline. Some
    // beaches are narrower than half a cell and have no dry centre.
    for(const side of [0,1]){
      const sign=side?1:-1, x=sign*extent(i,side),k=side?m-1:0;
      const dry=exposed(i,side),h=val(i,k),rise=val(i,27);
      const margin=sign*(x-centreOffset(i,k));
      let z=h<=0?bed(i,k):0;
      if(h>0&&dry>0&&margin>dry)z=-h*dry/(margin-dry);
      const add=(d,v)=>points[side?'push':'unshift']([...point(i,d),v,h===0]);
      // The forest beyond the original channel has its own marsh symbol.
      const fringe=flood(i,side);
      if(fringe)add(edge(i,side?m:0),rise*Math.min(1,fringe/.6));
      else add(x,z);
    }
    return points;
  }
  // Clip a quadrilateral by a signed-depth contour, interpolating both
  // across and along the channel. Islands have their own categorical mask.
  function clip(path,points,limit,island=false){
    const delta=p=>island?(p[3]?-1:1):p[2]-limit;
    let a=points[3],u=delta(a),started=false;
    function vertex(x,y){
      if(started)path.lineTo(x,y);else path.moveTo(x,y);
      started=true;
    }
    for(const b of points){
      const v=delta(b);
      if((u<0)!==(v<0)){
        const t=u/(u-v);
        vertex(a[0]+t*(b[0]-a[0]),a[1]+t*(b[1]-a[1]));
      }
      if(v<0)vertex(b[0],b[1]);
      a=b;u=v;
    }
    if(started)path.closePath();
  }
  let hatch,marsh;
  function marshPattern(g){
    if(!marsh){
      const tile=document.createElement('canvas');tile.width=24;tile.height=20;
      const t=tile.getContext('2d');
      t.fillStyle='#89d5cfcc';t.fillRect(0,0,24,20);
      t.strokeStyle='#317e79';t.lineWidth=1.2;t.lineCap='round';t.beginPath();
      for(const [x,y] of [[6,8],[18,18]]){
        t.moveTo(x-5,y);t.lineTo(x+5,y);
        t.moveTo(x-2,y-2);t.lineTo(x-3.5,y-5);
        t.moveTo(x,y-2);t.lineTo(x,y-6);t.moveTo(x+2,y-2);t.lineTo(x+3.5,y-5);
      }
      t.stroke();marsh=g.createPattern(tile,'repeat');
    }
    return marsh;
  }
  function pattern(g){
    if(!hatch){
      const tile=document.createElement('canvas');tile.width=tile.height=8;
      const t=tile.getContext('2d');
      t.fillStyle='#f6d8694a';t.fillRect(0,0,8,8);
      t.strokeStyle='#fff0a6';t.lineWidth=2;t.beginPath();
      t.moveTo(-1,1);t.lineTo(1,-1);t.moveTo(-1,9);t.lineTo(9,-1);t.moveTo(7,9);t.lineTo(9,7);t.stroke();
      hatch=g.createPattern(tile,'repeat');
    }
    return hatch;
  }
  // On the full river, retain the widest exposed section per sandbar.
  // Suppress overlapping symbols when the long Ilet banks fit in a few pixels.
  const crests=[];
  for(const side of [0,1]){
    let peak;
    for(let i=first;i<=n;i++){
      if(i<n&&exposed(i,side)>0){
        if(peak===undefined||exposed(i,side)>exposed(peak,side))peak=i;
      }else if(peak!==undefined){
        if(exposed(peak,side)+beach(peak,side)>=2)crests.push({i:peak,side});
        peak=undefined;
      }
    }
  }
  const icons=[];
  function tents(g,point,visible,scale){
    icons.length=0;
    for(const {i,side} of landings){
      if(!visible(i))continue;
      const [x,y]=point(i,(side?1:-1)*(extent(i,side)+4));
      const size=scale<.28?5:10;
      if(icons.some(p=>Math.hypot(p.x-x,p.y-y)<size*1.7))continue;
      icons.push({x,y,i,k:side?m-1:0});
      g.save();g.translate(x,y);g.scale(size,size);g.lineJoin='round';
      g.beginPath();g.moveTo(-1,.7);g.lineTo(0,-1);g.lineTo(1,.7);
      g.lineTo(.25,.7);g.lineTo(0,-.14);g.lineTo(-.25,.7);g.closePath();
      g.lineWidth=.38;g.strokeStyle='#fffaf6';g.stroke();g.fillStyle='#722c67';g.fill();
      g.restore();
    }
  }
  function tentAt(x,y){return icons.find(p=>Math.hypot(x-p.x,y-p.y)<11);}
  function draw(g,{point,visible,scale},land){
    if(scale<.28){
      if(land)return;
      const dots=[];
      for(const {i,side} of crests){
        if(!visible(i))continue;
        const [x,y]=point(i,(side?1:-1)*(extent(i,side)-.5*exposed(i,side)));
        if(dots.some(([a,b])=>Math.hypot(x-a,y-b)<8))continue;
        dots.push([x,y]);
        g.beginPath();g.arc(x,y,3.7,0,2*Math.PI);g.fillStyle='#f4c76c';g.fill();
        g.lineWidth=1;g.strokeStyle='#87572c';g.stroke();
      }
      for(const p of patches){
        const [x,y]=point(p.mid,(p.side?1:-1)*extent(p.mid,p.side));
        g.beginPath();g.arc(x,y,4,0,2*Math.PI);g.fillStyle='#48a348';g.fill();
        g.lineWidth=1.3;g.strokeStyle='#fff';g.stroke();
      }
      tents(g,point,visible,scale);
      return;
    }
    const border=new Path2D(),wet=new Path2D(),dry=new Path2D(),islands=new Path2D(),grass=new Path2D();
    const flooded=new Path2D(),scarp=new Path2D(),ticks=new Path2D();
    let prev,prevIndex;
    for(let i=first;i<n-1;i++){
      if(!visible(i))continue;
      if(land){
        for(const side of [0,1]){
          const sign=side?1:-1;
          const band=(path,a,b,c,d)=>{
            path.moveTo(...point(i,sign*a));path.lineTo(...point(i+1,sign*b));
            path.lineTo(...point(i+1,sign*c));path.lineTo(...point(i,sign*d));path.closePath();
          };
          const a=extent(i,side),b=extent(i+1,side),c=b+beach(i+1,side),d=a+beach(i,side);
          if(flood(i,side)||flood(i+1,side))band(flooded,bank(i,side),bank(i+1,side),b,a);
          if(cliffsAt[side].has(i)){
            band(scarp,a,b,b+4,a+4);
            ticks.moveTo(...point(i,sign*(a+4)));ticks.lineTo(...point(i+1,sign*(b+4)));
            if(i%Math.max(1,Math.ceil(2/scale))===0){
              ticks.moveTo(...point(i,sign*(a+4)));ticks.lineTo(...point(i,sign*(a+.5)));
            }
          }
          if(c>b||d>a){
            const strength=(val(i,21+side)+val(i+1,21+side))/2000;
            const shore=new Path2D();band(shore,a,b,c,d);
            g.fillStyle='rgba(244,199,108,'+(.35+.65*strength)+')';g.fill(shore);
          }
          if(clearing(i,side)||clearing(i+1,side)){
            const u=d+clearing(i,side),v=c+clearing(i+1,side);
            band(grass,d,c,v,u);
            border.moveTo(...point(i,sign*u));border.lineTo(...point(i+1,sign*v));
          }
        }
        continue;
      }
      const a=prevIndex===i?prev:row(i,point),b=row(i+1,point);
      prev=b;prevIndex=i+1;
      for(let k=1;k<a.length;k++){
        const q=[a[k-1],b[k-1],b[k],a[k]];
        if(q.some(p=>p[2]<shoal))clip(wet,q,shoal);
        if(q.some(p=>p[2]<0))clip(dry,q,0);
        if(q.some(p=>p[3]))clip(islands,q,0,true);
      }
    }
    if(land){
      g.fillStyle=marshPattern(g);g.fill(flooded);
      g.fillStyle='#a8db78';g.fill(grass);
      g.strokeStyle='#438645';g.lineWidth=.8;g.stroke(border);
      g.fillStyle='#f0b575';g.fill(scarp);
      g.strokeStyle='#ae5126';g.lineWidth=1.6;g.stroke(ticks);
    }else{
      g.fillStyle=pattern(g);g.fill(wet);
      g.fillStyle='#f4c76c';g.fill(dry);
      g.fillStyle='#b6b589';g.fill(islands);
      tents(g,point,visible,scale);
    }
  }
  return {first,places,details,draw,outer,tip,stops,tentAt,flood};
};
