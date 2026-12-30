'use strict';
// This viewer only reads the exported model frames. Coordinates are Y-down on the map.
(() => {
  const {t:tr,lang}=window.ushut;
  const $ = id => document.getElementById(id);
  const clamp = (x, lo, hi) => Math.max(lo,Math.min(hi,x));
  const fmt = (x,d=1) => lang==='en'?x.toFixed(d):x.toFixed(d).replace('.',',');
  const signed = (x,d=1) => (x>0?'+':'')+fmt(x,d);
  const map=$('map'),cross=$('cross'),profile=$('profile'),long=$('long');
  const ink='#153e3b', muted='#526960', rule='#d9e0d7', accent='#b4471a', orange='#ef832b';
  const grades=[tr('Модельная оценка'),tr('Интерполяция'),tr('Sentinel-2 · слабый сигнал'),
                tr('Sentinel-2 · один снимок'),tr('Sentinel-2 · пара снимков'),tr('Берега OSM')];
  const layers=[
    {title:tr('Глубина, м'),max:3,palette:['#96ddcd','#36bcbc','#237d9b','#33487c','#28164c']},
    {title:tr('Скорость, м/с'),max:2,palette:['#155466','#178f88','#b1cc74','#f29a43','#a6301a']},
    {title:tr('Ширина по ближайшей точке OSM'),palette:['#8c634d','#e5a334','#a575ba','#287aa1','#11613f','#2959a6']},
    {title:tr('Дно, мм · размыв / намыв'),max:500,palette:['#6b3195','#396da6','#f7efce','#e5a547','#af4524']}
  ];
  const epochs=[0,1,6,48,96,144], times=[tr('Старт'),tr('30 мин'),tr('3 ч'),tr('24 ч'),tr('48 ч'),tr('72 ч')];
  const methods=[tr('Маннинг и кривизна'),tr('Мейнорд'),tr('Алтунин'),tr('Мейнорд с нижней границей'),tr('Сооружение')];
  const layerKeys=['depth','speed','width','bed'];
  const frames=new Map(), terrain=new Image();
  let ilet,split,observations,inlet,route,rail,bob;
  const showBanks=()=>epoch===144&&$('routeBanks').checked;
  let meta,n,m,data,frame,levels,reference,initialLevels,scour,averages,peaks,peakStrips,selected,j,layer=0,epoch=0,requested=0,timer=0;
  let worldWidth,worldHeight,ex,ey,nx,ny,stationMin,stationMax,zmin,zmax;
  let mx=0,my=0,scale=1,minimum=1,mapW,mapH,fitTop,fitBottom,renderQueued=false;
  const at=(i,c)=>data[i*11+c],grade=i=>at(i,8);
  // Float32 station values lose centimetres near the finish.
  const dist=i=>i===n-1?+(ilet.mouth+ilet.length).toFixed(3):at(i,10);
  const base=(i,k)=>(i*m+k)*4;
  const surface=i=>levels[3*i], leftToe=i=>levels[3*i+1], rightToe=i=>levels[3*i+2];
  // Banks retreat outwards. The interior edges keep their original offsets from the OSM axis.
  const width=i=>at(i,2)+leftToe(i)+rightToe(i);
  const edge=(i,k)=>at(i,2)*(k/m-.5)+(k===0?-leftToe(i):k===m?rightToe(i):0);
  const centreOffset=(i,k)=>(edge(i,k)+edge(i,k+1))/2;
  const stripWidth=(i,k)=>edge(i,k+1)-edge(i,k);
  const fraction=(i,k)=>centreOffset(i,k)/at(i,2);
  const strip=(i,y)=>clamp(Math.floor(m*(y/at(i,2)+.5)),0,m-1);
  const method=(i,k)=>i<split?scour[i*7+k]:NaN;
  // Negative values encode sand above water. Never count them as negative
  // depth in the section means, map, whole-river profile or CSV.
  const depth=(i,k)=>Math.max(0,frame[base(i,k)])/1000;
  const dryName=(i,k)=>i<split?tr('Суша'):frame[base(i,k)]<0?tr('Коса'):tr('Остров');
  const waterLabel=(i,k)=>depth(i,k)?fmt(depth(i,k),3)+tr(' м'):dryName(i,k);
  const speed=(i,k)=>Math.hypot(frame[base(i,k)+1],frame[base(i,k)+2])/1000;
  const day=()=>ilet.days[epochs.indexOf(epoch)];
  const elapsed=i=>i<split?epoch*meta.seconds:day()*86400;
  function discharge(i){
    if(i<split)return at(i,7);
    const t=clamp((dist(i)-ilet.mouth)/65,0,1);
    return ilet.entrance+(ilet.stages[epochs.indexOf(epoch)]-ilet.entrance)*t*t*(3-2*t);
  }
  function observation(i,k,season){
    if(i<split)return NaN;
    const b=observations[(season*ilet.n+i-split)*m+k];
    return b===255?NaN:b/254;
  }
  // The solver exports the actual change in bed elevation, including dry strips.
  const bed=(i,k)=>frame[base(i,k)+3];
  function average(i,from,to,measure=depth){
    let sum=0;
    for(let k=from;k<to;k++)sum+=measure(i,k)*stripWidth(i,k);
    return sum/(edge(i,to)-edge(i,from));
  }
  function updateProfiles(){
    averages=new Float64Array(n);peaks=new Float64Array(n);peakStrips=new Uint8Array(n);
    for(let i=0;i<n;i++){
      averages[i]=average(i,0,m);
      for(let k=0;k<m;k++)if(depth(i,k)>peaks[i]){
        peaks[i]=depth(i,k);peakStrips[i]=k;
      }
    }
  }
  const cell=(i,k)=>layer===0?depth(i,k):layer===1?speed(i,k):layer===3?bed(i,k):grade(i);
  const mX=x=>(x-mx)*scale+mapW/2,mY=y=>(y-my)*scale+mapH/2;
  const wX=x=>mx+(x-mapW/2)/scale,wY=y=>my+(y-mapH/2)/scale;
  const stationByDistance=d=>d>=(dist(n-2)+dist(n-1))/2?n-1:clamp(Math.round(d/meta.step),0,n-2);
  function ctx(elem){
    const dpr=Math.min(devicePixelRatio||1,2),w=elem.clientWidth,h=elem.clientHeight;
    if(elem.width!==Math.round(w*dpr)||elem.height!==Math.round(h*dpr)){
      elem.width=Math.round(w*dpr);elem.height=Math.round(h*dpr);
    }
    const g=elem.getContext('2d');
    g.setTransform(dpr,0,0,dpr,0,0);
    g.clearRect(0,0,w,h);
    g.font='12px system-ui, sans-serif';
    g.fillStyle=muted;g.strokeStyle=rule;g.textBaseline='middle';
    return g;
  }
  function ramp(colors){
    const rgb=colors.map(c=>[1,3,5].map(k=>parseInt(c.slice(k,k+2),16)));
    return Array.from({length:128},(_,i)=>{
      const f=i*(rgb.length-1)/127,k=Math.min(rgb.length-2,Math.floor(f));
      return 'rgb('+rgb[k].map((v,a)=>Math.round(v+(rgb[k+1][a]-v)*(f-k))).join(',')+')';
    });
  }
  layers.forEach(l=>l.ramp=ramp(l.palette));
  function color(z){
    if(!Number.isFinite(z))return '#849796';
    const l=layers[layer];
    if(layer===3)z=(z+l.max)*.5;
    return layer===2?l.palette[z]:l.ramp[clamp(Math.round(z*127/l.max),0,127)];
  }
  const sand='#e4c789';
  function legend(){
    document.querySelectorAll('[data-layer]').forEach(btn=>btn.setAttribute('aria-pressed',String(+btn.dataset.layer===layer)));
    const l=layers[layer];
    if(layer===2){
      $('legend').innerHTML='<div class="stack">'+grades.map((v,i)=>'<div><i class="chip" style="--color:'+l.palette[i]+'"></i>'+v+'</div>').join('')+'</div>';
    } else {
      $('legend').innerHTML='<strong>'+l.title+'</strong><div class="ramp"></div><div class="flex"><span>0</span><span>'+fmt(l.max/2,2)+'</span><span>≥ '+fmt(l.max)+'</span></div>';
      if(layer===3)$('legend').querySelector('.flex').innerHTML='<span>≤ −500</span><span>0</span><span>≥ +500</span>';
      $('legend').querySelector('.ramp').style.background='linear-gradient(to right,'+l.palette.join(',')+')';
      if(layer<2)$('legend').innerHTML+='<div class="dry"><i class="chip" style="--color:'+sand+'"></i>'+tr('Суша')+'</div>';
    }
  }
  async function load(url){
    const r=await fetch(url);
    if(!r.ok) throw Error(url+' · HTTP '+r.status);
    return r;
  }
  async function binary(url,Type,size){
    const buf=await (await load(url)).arrayBuffer();
    if(buf.byteLength!==size*Type.BYTES_PER_ELEMENT)throw Error(tr('Размер файла ')+url+tr(' не совпадает с сеткой'));
    if(Type.BYTES_PER_ELEMENT===1||new Uint8Array(new Uint16Array([1]).buffer)[0]===1)return new Type(buf);
    const v=new DataView(buf),a=new Type(size);
    for(let k=0;k<size;k++)a[k]=Type===Int16Array?v.getInt16(k*2,true):v.getFloat32(k*4,true);
    return a;
  }
  // The last (short) Yushut section is replaced by the next regular five-metre
  // station on the Ilet. Both datasets keep their original binary packing.
  function join(head,tail,stride){
    const out=new head.constructor(n*stride);
    out.set(head.subarray(0,split*stride));
    out.set(tail,split*stride);
    return out;
  }
  function getFrame(e){
    const id=e===144?'':e;
    if(!frames.has(e))frames.set(e,Promise.all([
      binary('flow/e'+e+'.bin',Int16Array,meta.n*m*4),
      binary('flow/z'+e+'.bin',Float32Array,meta.n*3),
      binary('data/ilet-e'+id+'.bin?v=season1',Int16Array,ilet.n*m*4),
      binary('data/ilet-z'+id+'.bin?v=season1',Float32Array,ilet.n*3)
    ]).then(([f,z,fi,zi])=>[join(f,fi,m*4),join(z,zi,3)])
      .catch(err=>{frames.delete(e);throw err;}));
    return frames.get(e);
  }
  function stop(){
    clearInterval(timer);timer=0;$('play').classList.remove('playing');$('play').setAttribute('aria-label',tr('Показать смену эпох'));
    $('play').title=tr('Показать смену эпох');
  }
  function fail(err){
    stop();$('loading').hidden=false;$('loading').textContent=tr('Не удалось открыть расчёт. ')+err.message;
  }
  function clock(){
    const tail=selected>=split,ix=epochs.indexOf(epoch);
    const label=k=>tail?ilet.days[k]+tr(' сут'):times[k];
    const when=label(ix);
    $('epochLabel').textContent=when;
    $('duration').textContent=tail?tr('Илеть')+' · '+fmt(discharge(selected),1)+tr(' м³/с'):tr('Юшут')+' · '+tr('Эпоха ')+epoch;
    $('epoch').setAttribute('aria-valuetext',when+' · '+$('duration').textContent);
    [...$('ticks').children].forEach((btn,k)=>{
      btn.textContent=label(k);
      btn.setAttribute('aria-pressed',String(k===ix));
    });
  }
  async function setEpoch(e){
    const seq=++requested;
    $('epoch').value=epochs.indexOf(e);
    $('epochLabel').textContent=tr('Загрузка…');
    try {
      const values=await getFrame(e);
      if(seq!==requested)return;
      [frame,levels]=values;epoch=e;
      $('loading').hidden=true;
      updateProfiles();
      if(j==null)j=peakStrips[selected];
      $('tip').hidden=true; refresh();
    } catch(err){if(seq===requested)fail(err);}
  }
  async function init(){
    [meta,ilet]=await Promise.all(['meta','ilet-meta'].map(name=>load('data/'+name+'.json?v=route2').then(r=>r.json())));
    split=meta.n-1;n=split+ilet.n;m=meta.across;
    if(!Number.isInteger(n)||n<2||m!==17||!Number.isFinite(ilet.entrance)||
       ![ilet.days,ilet.stages].every(a=>Array.isArray(a)&&a.length===epochs.length&&a.every(Number.isFinite)))
      throw Error(tr('Неверная геометрия'));
    const args=new URLSearchParams(location.search);
    const initial=args.has('e')&&epochs.includes(+args.get('e'))?+args.get('e'):144;
    const [head,tail,initialModels,[start,z0],water,,banks]=await Promise.all([
      binary('data/river.bin',Float32Array,meta.n*11),binary('data/ilet-geo.bin?v=season1',Float32Array,ilet.n*11),
      binary('flow/scour.bin',Float32Array,meta.n*7),getFrame(0),binary('data/ilet-water.bin?v=season1',Uint8Array,2*ilet.n*m),getFrame(initial),
      binary('data/journey.bin?v=sites1',Int16Array,12+(n-meta.start/meta.step)*(m+11))]);
    observations=water;
    data=join(head,tail,11);scour=initialModels;reference=start;initialLevels=z0;
    long.setAttribute('aria-valuemax',n-1);
    const [west,south,east,north]=meta.bounds;
    const kx=111320*Math.cos((north+south)*Math.PI/360);
    inlet=ilet.inlet.map(([lon,lat,w])=>[(lon-west)*kx,(north-lat)*111320,w]);
    worldWidth=(east-west)*kx;worldHeight=(north-south)*111320;
    ex=new Float64Array(n);ey=new Float64Array(n);nx=new Float64Array(n);ny=new Float64Array(n);
    stationMin=[Infinity,Infinity];stationMax=[-Infinity,-Infinity];zmin=Infinity;zmax=-Infinity;
    for(let i=0;i<n;i++){
      ex[i]=(at(i,0)-west)*kx;ey[i]=(north-at(i,1))*111320;
      nx[i]=Math.cos(at(i,9))*at(i,2);ny[i]=Math.sin(at(i,9))*at(i,2);
      stationMin[0]=Math.min(stationMin[0],ex[i]);stationMin[1]=Math.min(stationMin[1],ey[i]);
      stationMax[0]=Math.max(stationMax[0],ex[i]);stationMax[1]=Math.max(stationMax[1],ey[i]);
      zmin=Math.min(zmin,at(i,3),at(i,6));zmax=Math.max(zmax,at(i,3),at(i,6));
    }
    zmin=Math.floor(zmin/10)*10;zmax=Math.max(zmin+10,Math.ceil(zmax/10)*10);
    $('region').textContent=tr('Марий Эл  ·  ')+fmt(dist(n-1)/1000,2)+tr(' км  ·  шаг ')+meta.step+tr(' м');
    const s=args.get('s');
    layer=Math.max(0,layerKeys.indexOf(args.get('layer')));
    selected=stationByDistance(s!==null&&Number.isFinite(+s)?+s:108960);
    if(args.has('j')&&Number.isInteger(+args.get('j')))j=clamp(+args.get('j')-1,0,m-1);
    $('epoch').max=epochs.length-1;
    epochs.forEach((e,k)=>{
      const label=document.createElement('button');label.textContent=times[k];
      label.onclick=()=>{stop();setEpoch(e);};$('ticks').appendChild(label);
    });
    for(const [s,name] of [[108960,tr('Крутая излучина')],[109615,tr('Отмель')],[111670,tr('Пологий изгиб')]]){
      $('structure').add(new Option(fmt(s/1000,3)+tr(' км · ')+name,stationByDistance(s)));
    }
    $('structure').add(new Option(fmt(ilet.mouth/1000,3)+tr(' км · ')+tr('Слияние Юшута и Илети'),split));
    for(const [s,name] of [[140500,tr('Летняя протока слева')],[141705,tr('Летняя протока справа')]])
      $('structure').add(new Option(fmt(s/1000,3)+tr(' км · ')+tr('Илеть')+' · '+name,stationByDistance(s)));
    meta.structures=(meta.structures||[]).concat(ilet.structures);
    rail=meta.structures.find(s=>s.osm===760696351);
    // The named OSM point is on dry land. Its own coordinate and the
    // closest launchable cross section are two separate positions.
    bob=[(48.3252434-west)*kx,(north-56.2963359)*111320];
    for(const site of meta.structures){
      $('structure').add(new Option(fmt(site.s/1000,2)+tr(' км · ')+(site.i===n-1?tr('Антистапель')+' · ':'')+tr(site.label),site.i));
    }
    route=window.ushut.routeLayer(banks,{meta,n,m,split,dist,edge,centreOffset,fmt,lang,tr,rail});
    $('routeBanks').checked=args.get('banks')!=='0';
    meta.wood=meta.wood||[];
    const models=meta.wood.filter(t=>t.kind==='model').length, observed=meta.wood.length-models;
    $('woodText').textContent=models?(tr('Сценарий · ')+models+tr(' деревьев')+(observed?tr(', отмечено · ')+observed:'')):tr('Деревья · ')+observed+tr(' набл.');
    if(!meta.wood.length){$('wood').disabled=true;$('wood').checked=false;$('woodText').textContent=tr('Нет отмеченных завалов');}
    fit();legend();
    terrain.onload=queueMap;terrain.src='data/relief.jpg';
    await setEpoch(initial);
    if(!frame)return;
    if(s!==null&&args.get('view')!=='river')focus();
    events();
    new ResizeObserver(()=>{
      const old=scale/minimum;
      dimensions();
      if(old<=1.001)fit();else scale=clamp(old*minimum,minimum,maximum());
      refresh();
    }).observe($('viewport'));
  }
  function dimensions(){
    mapW=map.clientWidth;mapH=map.clientHeight;
    const spanX=stationMax[0]-stationMin[0],spanY=stationMax[1]-stationMin[1];
    // Reserve room for the legend if it would cover the lower reaches.
    const sideGap=(mapW-spanX*(mapH-134)/spanY)/2;
    fitBottom=sideGap>267?62:mapW<=550?176:218;
    if(mapH<395)fitBottom=62;
    // The source must clear both rows of controls, including a wrapped
    // route key on a narrow phone. Keep the same fit across epochs.
    fitTop=mapW<850?127:78;
    if(mapW<=550)fitBottom=188;
    minimum=Math.min((mapW-58)/spanX,(mapH-fitTop-fitBottom)/spanY);
    minimum=Math.max(.00001,minimum);
  }
  function fit(){
    dimensions();scale=minimum;
    mx=(stationMax[0]+stationMin[0])/2;
    my=(stationMax[1]+stationMin[1])/2+(fitBottom-fitTop)/(2*scale);
    queueMap();
  }
  function maximum(){return Math.min(70,Math.min(mapW,mapH)/6);}
  function centre(){
    mx=ex[selected];my=ey[selected];queueMap();
  }
  function focus(){
    // Include both inundated banks when jumping to the former railway.
    const flood=showBanks()&&selected>=route.first?
      Math.max(route.flood(selected,0),route.flood(selected,1)):0;
    const span=Math.max(width(selected)*3.8, 2.9*(width(selected)/2+flood));
    scale=clamp(Math.min(mapW,mapH)/span,minimum,maximum());
    centre();
  }
  function zoom(f,x=mapW/2,y=mapH/2){
    const wx=wX(x),wy=wY(y);
    scale=clamp(scale*f,minimum,maximum());
    if(scale<=minimum)fit();
    else {mx=wx-(x-mapW/2)/scale;my=wy-(y-mapH/2)/scale;queueMap();}
    syncUrl();
  }
  function queueMap(){
    if(renderQueued||!frame)return;
    renderQueued=true;
    requestAnimationFrame(()=>{renderQueued=false;drawMap();});
  }
  function line(g,x,y,a,b,c=rule,t=1){
    g.beginPath();g.moveTo(x,y);g.lineTo(a,b);g.strokeStyle=c;g.lineWidth=t;g.stroke();
  }
  function dot(g,x,y,r,c,outline='#fffef7',width=2){
    g.beginPath();g.arc(x,y,r,0,2*Math.PI);g.fillStyle=c;g.fill();
    g.strokeStyle=outline;g.lineWidth=width;g.stroke();
  }
  function label(g,text,x,y,align='left',c=ink){
    g.textAlign=align;g.fillStyle=c;g.lineJoin='round';
    g.lineWidth=3.5;g.strokeStyle='#f5f9edd9';g.strokeText(text,x,y);g.fillText(text,x,y);
  }
  function nice(target){
    const p=10**Math.floor(Math.log10(target));
    return p*(target/p>=5?5:target/p>=2?2:1);
  }
  function backdrop(g){
    g.fillStyle='#ebe4cd';g.fillRect(0,0,mapW,mapH);
    if(terrain.naturalWidth){
      g.drawImage(terrain,mX(0),mY(0),worldWidth*scale,worldHeight*scale);
      if(scale<=.2){
        const veil=g.createLinearGradient(mX(0),0,mX(worldWidth),0);
        for(const [pos,c] of [[0,'#ebe4cd'],[.09,'#ebe4cd00'],[.91,'#ebe4cd00'],[1,'#ebe4cd']])veil.addColorStop(pos,c);
        const edges=g.createLinearGradient(0,mY(0),0,mY(worldHeight));
        for(const [pos,c] of [[0,'#ebe4cd'],[.06,'#ebe4cd00'],[.94,'#ebe4cd00'],[1,'#ebe4cd']])edges.addColorStop(pos,c);
        for(const grad of [veil,edges]){g.fillStyle=grad;g.fillRect(0,0,mapW,mapH);}
      }
      if(scale>1){
        g.fillStyle='rgba(249,245,223,.22)';g.fillRect(0,0,mapW,mapH);
      }
    }
    const stride=nice(205/scale);
    for(let x=Math.ceil(wX(0)/stride)*stride;x<wX(mapW);x+=stride)line(g,mX(x),0,mX(x),mapH,'#52735624');
    for(let y=Math.ceil(wY(0)/stride)*stride;y<wY(mapH);y+=stride)line(g,0,mY(y),mapW,mY(y),'#52735624');
  }
  function ruler(g){
    const len=nice(Math.min(123,mapW*.28)/scale),x=mapW-23,y=mapH-52,x1=x-len*scale;
    for(const [c,w] of [['#fbfdee',4],[ink,1.7]]){
      line(g,x,y,x1,y,c,w);line(g,x,y-6,x,y+2,c,w);line(g,x1,y-6,x1,y+2,c,w);
    }
    g.font='600 12px system-ui';label(g,(len>=1000?len/1000+tr(' км'):len+tr(' м')),x,y-16,'right');
    if(mapH>355){
      const a=mapW-39,b=mapW<=550?241:194;
      label(g,tr('С'),a,b-21,'center');
      g.beginPath();g.moveTo(a,b-12);g.lineTo(a-7,b+10);g.lineTo(a,b+5);g.lineTo(a+7,b+10);
      g.closePath();g.fillStyle=ink;g.fill();
    }
  }
  function meanColor(a,b){
    if(layer===2)return color(grade(a));
    let total=0;
    for(let i=a;i<b;i++)total+=layer===0?averages[i]:average(i,0,m,cell);
    return color(total/(b-a));
  }
  // At basin scale the line is widened. Close up, each band is one model cell across the channel.
  function drawChannel(g){
    const stride=Math.max(1,Math.floor(.92/(meta.step*scale))),pad=55+scale*70;
    const thin=scale<.28;
    g.lineCap='round';g.lineJoin='round';
    if(thin){
      g.beginPath();g.moveTo(mX(ex[0]),mY(ey[0]));
      for(let i=1;i<n;i+=stride)g.lineTo(mX(ex[i]),mY(ey[i]));
      g.lineTo(mX(ex[n-1]),mY(ey[n-1]));
      g.lineWidth=5.2;g.strokeStyle='#fffef4d9';g.stroke();
      g.lineWidth=4;g.strokeStyle='#295956';g.stroke();
    }
    for(let a=0;a<n-1;a+=stride){
      const b=Math.min(n-1,a+stride),ax=mX(ex[a]),ay=mY(ey[a]),bx=mX(ex[b]),by=mY(ey[b]);
      if(Math.max(ax,bx)<-pad||Math.min(ax,bx)>mapW+pad||Math.max(ay,by)<-pad||Math.min(ay,by)>mapH+pad)continue;
      const w=scale*width(a);
      if(w<7&&thin){line(g,ax,ay,bx,by,meanColor(a,b),Math.max(w,3.1));continue;}
      const na=nx[a]*scale,nb=nx[b]*scale,ma=ny[a]*scale,mb=ny[b]*scale;
      for(let k=0;k<m;k++){
        const l=edge(a,k)/at(a,2),r=edge(a,k+1)/at(a,2);
        const L=edge(b,k)/at(b,2),R=edge(b,k+1)/at(b,2);
        g.beginPath();
        g.moveTo(ax+l*na,ay+l*ma);g.lineTo(bx+L*nb,by+L*mb);
        g.lineTo(bx+R*nb,by+R*mb);g.lineTo(ax+r*na,ay+r*ma);
        g.closePath();
        g.fillStyle=g.strokeStyle=layer<2&&depth(a,k)===0?sand:color(cell(a,k));g.lineWidth=.78;g.fill();g.stroke();
      }
      if(layer===1&&w>55&&a%Math.max(1,Math.ceil(45/(scale*meta.step)))===0){
        for(let k=2;k<m;k+=4){
          const f=fraction(a,k);
          const p=base(a,k),dir=at(a,9)+Math.atan2(frame[p+2],frame[p+1]);
          if(speed(a,k)<.002)continue;
          const len=clamp(12*speed(a,k),6,17);
          g.save();g.translate(ax+f*na,ay+f*ma);g.rotate(dir);
          line(g,0,0,0,-len,'#ffffffcf',1.4);
          line(g,-3,-len+4,0,-len,'#ffffffcf',1.4);line(g,3,-len+4,0,-len,'#ffffffcf',1.4);
          g.restore();
        }
      }
    }
  }
  const structureAt=i=>meta.structures.find(site=>site.i===i);
  function openFraction(site,k){
    const f=site.diameter/(2*at(site.i,2));
    let open=1;
    for(const c of site.centres)open-=m*Math.max(0,Math.min(c+f,(k+1)/m)-Math.max(c-f,k/m));
    return clamp(open,0,1);
  }
  function drawPiles(g){
    for(const site of meta.structures){
      const i=site.i,w=at(i,2)*scale;
      if(w<24||!site.centres.length)continue;
      const x=mX(ex[i]),y=mY(ey[i]),dx=nx[i]*scale,dy=ny[i]*scale;
      for(const c of site.centres){
        dot(g,x+dx*(c-.5),y+dy*(c-.5),Math.max(2,site.diameter*scale*.5),'#30282a','#fff6d6',1.4);
      }
    }
  }
  function drawMap(){
    const g=ctx(map);
    backdrop(g);
    // The upstream Ilet is geographic context only. No model cells there.
    g.lineCap='round';
    for(let k=1;k<inlet.length;k++){
      const [a,b,w]=inlet[k-1],[u,v,t]=inlet[k];
      line(g,mX(a),mY(b),mX(u),mY(v),'#8ebbc1',Math.max(2,scale*(w+t)/2));
    }
    const banks=showBanks(),pad=120*scale+12;
    const view={scale,
      point:(i,d)=>[mX(ex[i]+nx[i]*d/at(i,2)),mY(ey[i]+ny[i]*d/at(i,2))],
      visible:i=>Math.abs(ex[i]-mx)*scale<mapW/2+pad&&Math.abs(ey[i]-my)*scale<mapH/2+pad};
    if(banks)route.draw(g,view,true);
    drawChannel(g);
    if(banks)route.draw(g,view,false);
    const x=mX(ex[selected]),y=mY(ey[selected]);
    g.font='bold 13px system-ui, sans-serif';
    const labels=[[0,tr('Исток'),-1],[98684.8,tr('Мочалище'),1],[121106.9,tr('Мельница'),1],
      [dist(n-1),tr('Антистапель')+' · '+tr('А-295'),-1],[ilet.mouth,scale>.6?tr('Слияние'):tr('Илеть'),1],
      [ilet.structures[0].s,tr('Ж/д мост'),1]];
    if(banks&&scale>.025)labels.push([105738,tr('Бобровая поляна'),1,bob]);
    const used=[];
    if(scale>.6){
      // Label the incoming channel only. Its upstream end is outside the playable reach.
      const [u,v]=inlet[inlet.length-2],a=mX(u),b=mY(v);
      const dx=g.measureText(tr('Илеть')).width/2+4;
      if(a>dx&&a<mapW-dx&&b>62&&b<mapH-40&&Math.hypot(a-x,b-y)>55){
        label(g,tr('Илеть'),a,b,'center');used.push([a-dx,a+dx,b]);
      }
    }
    for(const [d,name,side,marker] of labels){
      const i=stationByDistance(d),a=mX(marker?marker[0]:ex[i]),b=mY(marker?marker[1]:ey[i]);
      if(a<0||a>mapW||b<0||b>mapH)continue;
      const extent=g.measureText(name).width+13;
      const overKey=b>mapH-218&&a-extent<254;
      const sign=a>mapW-extent?-1:a<extent||overKey?1:side;
      const l=sign===1?a:a-extent,r=sign===1?a+extent:a;
      const near=Math.hypot(x-a,y-b)<25;
      if(!near)dot(g,a,b,4,ink);
      if(near&&width(selected)*scale<=21)continue;
      const h=near?Math.max(72,b-Math.abs(ny[i])*scale/2-28):b;
      if(used.some(([left,right,y])=>r>left&&l<right&&Math.abs(y-h)<18))continue;
      label(g,name,a+10*sign,h,sign===1?'left':'right');
      used.push([l,r,h]);
    }
    if($('wood').checked)for(const tree of meta.wood){
      const i=tree.i,f=fraction(i,tree.j);
      const a=mX(ex[i]+nx[i]*f),b=mY(ey[i]+ny[i]*f);
      if(a<0||a>mapW||b<0||b>mapH)continue;
      const size=clamp(.12+4*scale,.14,1);
      g.save();g.translate(a,b);g.scale(size,size);
      line(g,-6,5,6,-5,'#fffffd',3+2/Math.sqrt(size));
      line(g,-6,5,6,-5,tree.kind==='model'?'#ab5d21':'#64192b',2.8+1/Math.sqrt(size));
      g.restore();
    }
    for(const site of [rail,...ilet.structures]){
      const i=site.i,a=mX(ex[i]),b=mY(ey[i]),u=nx[i]*scale*.56,v=ny[i]*scale*.56;
      if(width(i)*scale<24)continue;
      line(g,a-u,b-v,a+u,b+v,'#fff9d0c0',5);
      line(g,a-u,b-v,a+u,b+v,'#523d2c',1.5);
    }
    const w=width(selected)*scale;
    $('sample').hidden=w<=21||x<0||x>mapW||y<0||y>mapH;
    $('sample').textContent='№ '+(j+1)+' · '+waterLabel(selected,j);
    if(w>21){
      const dx=nx[selected]*scale,dy=ny[selected]*scale;
      const f=fraction(selected,j),l=edge(selected,0)/at(selected,2),r=edge(selected,m)/at(selected,2);
      line(g,x+dx*l,y+dy*l,x+dx*r,y+dy*r,'#fffffe',4);
      line(g,x+dx*l,y+dy*l,x+dx*r,y+dy*r,accent,1.8);
      dot(g,x+dx*f,y+dy*f,5,orange);
      if(w>51){
        const t=15/(scale*at(selected,2));
        label(g,tr('Л'),x+dx*(l-t),y+dy*(l-t),'center');label(g,tr('П'),x+dx*(r+t),y+dy*(r+t),'center');
        g.save();g.translate(x,y);g.rotate(at(selected,9));
        for(const [c,weight] of [['white',4],[ink,2]]){
          line(g,0,-9,0,-31,c,weight);line(g,0,-31,5,-25,c,weight);line(g,0,-31,-5,-25,c,weight);
        }
        g.restore();
      }
    } else {
      dot(g,x,y,7,orange,'#fffcf1',2.8);
      const side=x>mapW-142?-1:1;
      label(g,(Math.abs(dist(selected)-98685)<60?tr('Мочалище'):fmt(dist(selected)/1000,2)+tr(' км')),x+side*13,y,side>0?'left':'right',accent);
    }
    drawPiles(g);
    ruler(g);
    $('out').disabled=scale<=minimum;$('in').disabled=scale>=maximum();
  }
  const xLeft=40,xRight=12;
  const wetRamp=ramp(['#f0e4c4','#a5d9ce','#347ba3','#152e59']);
  function seasonalSection(i){
    $('seasonal').hidden=i<split;
    if(i<split)return;
    const canvas=$('seasons'),g=ctx(canvas),w=canvas.clientWidth-xLeft-xRight;
    const readings=[];
    for(const [season,title] of [tr('Весна'),tr('Лето')].entries()){
      const top=season*18+2;
      g.font='11px system-ui';g.textAlign='right';g.fillStyle=muted;
      g.fillText(title,xLeft-4,top+6.5,xLeft-5);
      for(let k=0;k<m;k++){
        const f=observation(i,k,season),x=xLeft+Math.round(w*k/m),right=xLeft+Math.round(w*(k+1)/m);
        g.fillStyle=Number.isFinite(f)?wetRamp[Math.round(127*f)]:'#d9ddda';
        g.fillRect(x,top,right-x-1,13);
        if(k===j){
          g.strokeStyle=orange;g.lineWidth=2;g.strokeRect(x+1,top,right-x-3,13);
          readings.push(title+' '+(Number.isFinite(f)?fmt(f,2):'—'));
        }
      }
    }
    canvas.setAttribute('aria-valuenow',j+1);
    canvas.setAttribute('aria-valuetext',tr('Полоса ')+(j+1)+' · '+readings.join(' · '));
    $('wetLegend').textContent=Number.isFinite(observation(i,j,0))?tr('Чем темнее синий, тем увереннее видна вода.'):tr('Под мостом вода на снимке не видна.');
  }
  function crossSection(){
    const g=ctx(cross),w=cross.clientWidth,h=cross.clientHeight,i=selected;
    const top=12,bottom=h-9,last=w-xRight;
    const X=y=>xLeft+(y-edge(i,0))/width(i)*(last-xLeft);
    let max=Math.max(.15,peaks[i]),high=0;
    for(let k=0;k<m;k++){
      const p=base(i,k);
      max=Math.max(max,reference[p]/1000);
      high=Math.max(high,-frame[p]/1000,-reference[p]/1000);
    }
    max=Math.ceil(max*5)*.2;
    const Y=z=>top+(bottom-top)*(z+high)/(max+high),waterline=Y(0);
    g.fillStyle='#f0e5ce';g.fillRect(xLeft,waterline,last-xLeft,bottom-waterline);
    function trace(initial){
      g.beginPath();
      for(let k=0;k<m;k++){
        const x=X(initial?at(i,2)*((k+.5)/m-.5):centreOffset(i,k));
        const y=Y((initial?reference:frame)[base(i,k)]/1000);
        g.lineTo(x,y);
      }
      g.lineWidth=initial?1.8:2.5;g.strokeStyle=initial?accent:'#08756d';
      if(initial)g.setLineDash([4,4]);g.stroke();g.setLineDash([]);
      if(!initial){
        g.lineTo(X(centreOffset(i,m-1)),waterline);g.lineTo(X(centreOffset(i,0)),waterline);
        g.fillStyle=sand;g.fill();
        g.save();g.clip();
        g.fillStyle='#addfd8';g.fillRect(xLeft,waterline,last-xLeft,bottom-waterline);
        g.restore();
      }
    }
    trace(false);
    g.textAlign='right';g.fillStyle=muted;
    for(let t=0;t<=4;t++){
      const z=max*t/4;
      line(g,xLeft,Y(z),last,Y(z),t?'#1c5d502c':'#186761');
      g.fillText(t?fmt(z,2):tr('0 м'),xLeft-5,Y(z));
    }
    if(epoch)trace(true);
    for(let k=0;k<m;k++){
      const c=depth(i,k)>0?'#08756d':'#9d6425';
      dot(g,X(centreOffset(i,k)),Y(frame[base(i,k)]/1000),2.45,c,c,.5);
    }
    const site=structureAt(i);
    if(site){
      for(const c of site.centres){
        const px=X((c-.5)*at(i,2)),pw=Math.max(2,(last-xLeft)*site.diameter/width(i));
        const d=depth(i,Math.floor(c*m));g.fillStyle='#30282a';
        g.fillRect(px-pw/2,waterline-5,pw,Y(d)-waterline+5);
        dot(g,px,waterline-5,3.4,'#30282a','#fff6d6',1);
      }
    }
    const p=base(i,j),x=X(centreOffset(i,j)),y=Y(frame[p]/1000);
    line(g,x,top-5,x,bottom+3,accent,1.5);dot(g,x,y,4.8,orange);
    const tx=clamp(x,xLeft+36,last-36),ty=y>48?y-21:y+21;
    g.fillStyle=ink;g.fillRect(tx-33,ty-10,66,20);
    g.font='bold 12px system-ui';g.textAlign='center';g.fillStyle='white';
    g.fillText(frame[p]<0?signed(-frame[p]/1000,2)+tr(' м'):waterLabel(i,j),tx,ty,62);
    const offset=centreOffset(i,j)-edge(i,0);
    $('offset').textContent=fmt(offset,2)+tr(' м');
    $('cellNo').textContent='№ '+(j+1)+tr(' слева');
    $('depth').textContent=waterLabel(i,j);
    $('speed').textContent=fmt(speed(i,j),3)+tr(' м/с');
    cross.setAttribute('aria-valuenow',j+1);
    cross.setAttribute('aria-valuetext',tr('Полоса ')+(j+1)+tr(', глубина ')+waterLabel(i,j));
    // Atlas labels are one-based, while the game takes a zero-based strip.
    $('launch').href=$('topLaunch').href='../?view=river&at='+dist(i)+'&j='+j+'&lang='+lang;
    if(i<split){
      const station='?s='+dist(i)+'&j='+(j+1)+'&lang='+lang;
      $('depthStudy').href='depth/'+station+'&seed=1&stage=final';
      $('bend').href='bends/'+station;
      $('bankStudy').href='banks/'+station+'&e=48';
    }
    $('launchCell').textContent='№ '+(j+1)+' →';
    $('selectedStage').textContent=epoch?tr('Через ')+(i>=split?day()+tr(' сут'):times[epochs.indexOf(epoch)]):tr('Старт');
    $('initial').hidden=!epoch;
    $('vectors').textContent=frame[p]<0?tr('Высота над водой ')+fmt(-frame[p]/1000,3)+tr(' м'):
      frame[p]===0?tr('Суша'):tr('Вдоль ')+fmt(frame[p+1]/1000,3)+tr(' · вправо ')+signed(frame[p+2]/1000,3)+tr(' м/с');
    const dz=Math.max(0,frame[p])-Math.max(0,reference[p]),change=bed(i,j);
    $('delta').textContent=epoch?'Δ '+tr('Глубина ')+signed(dz,0)+tr(' мм · ')+(change>0?tr('намыв '):change<0?tr('размыв '):tr('дно '))+Math.abs(change)+tr(' мм'):tr('До первого шага переноса песка');
    route.details(i,j,epoch===144);
    seasonalSection(i);
  }
  function summary(){
    const i=selected,mid=Math.floor(m/2),left=average(i,0,mid),right=average(i,mid+1,m);
    const k=i<split?method(i,0):iletCurvature(i),turn=Math.abs(k)*at(i,2)>=.1,diff=k>0?left-right:right-left;
    $('left').textContent=tr('Левый')+(turn?(k>0?tr(' · внешний'):tr(' · внутренний')):'');
    $('right').textContent=tr('Правый')+(turn?(k>0?tr(' · внутренний'):tr(' · внешний')):'');
    $('leftMean').textContent=fmt(left,3)+tr(' м');$('rightMean').textContent=fmt(right,3)+tr(' м');
    $('peakDepth').textContent=fmt(peaks[i],3)+tr(' м');
    $('bendInfo').textContent=(turn?(k>0?tr('Правый'):tr('Левый'))+tr(' поворот. ')+
      (Math.abs(diff)<.0005?tr('Обе половины одинаковой глубины.'):tr('Снаружи в среднем ')+
      (diff>0?tr('глубже'):tr('мельче'))+tr(' на ')+fmt(Math.abs(diff)*100,1)+tr(' см.')):tr('Средняя глубина ')+fmt(averages[i],3)+tr(' м.'))+
      tr(' Максимум в полосе ')+(peakStrips[i]+1)+'.';
    const code=method(i,1),box=$('estimate');
    box.hidden=i>=split;
    if(box.hidden){box.textContent='';return;}
    box.textContent=methods[code];
    if(code>=1&&code<=3){
      box.textContent+=tr(' · оценка максимума всей излучины до расчёта ')+fmt(method(i,2),2)+
        tr(' м. Радиус ')+fmt(method(i,3),0)+tr(' м. Выше поворота ширина ')+fmt(method(i,4))+
        tr(' м, средняя глубина ')+fmt(method(i,5),2)+tr(' м. ');
      const target=stationByDistance(method(i,6));
      if(target!==i){
        const btn=document.createElement('button');btn.className='link';
        btn.textContent=tr('К центру поправки · ')+fmt(dist(target)/1000,3)+tr(' км ↗');
        btn.onclick=()=>{pick(target,peakStrips[target]);focus();};box.appendChild(btn);
      }
    }else box.textContent+=tr(' · без эмпирической оценки максимума.');
  }
  // Every section contributes, even when the entire river is shown within a few hundred pixels.
  function depthCourse(){
    const g=ctx(long),w=long.clientWidth,h=long.clientHeight,last=dist(n-1);
    const W=Math.max(1,Math.floor(w-xLeft-xRight)),top=12,bottom=h-21;
    const bins=Math.min(n,W),means=new Float64Array(bins),maxima=new Float64Array(bins);
    let max=.1;
    for(let b=0;b<bins;b++){
      const from=Math.floor(b*n/bins),to=Math.floor((b+1)*n/bins);
      for(let i=from;i<to;i++){
        means[b]+=averages[i];
        maxima[b]=Math.max(maxima[b],peaks[i]);
      }
      means[b]/=to-from;max=Math.max(max,maxima[b]);
    }
    max=Math.ceil(max*2)/2;
    const X=d=>xLeft+W*d/last,Y=z=>top+(bottom-top)*z/max;
    g.textAlign='right';g.fillStyle=muted;
    for(const z of [0,max/2,max]){
      line(g,xLeft,Y(z),xLeft+W,Y(z));
      g.fillText(z?fmt(z,2):tr('0 м'),xLeft-6,Y(z));
    }
    for(const [values,c] of [[maxima,'#274582'],[means,'#008477']]){
      g.beginPath();
      for(let k=0;k<bins;k++)g.lineTo(xLeft+(k+.5)*W/bins,Y(values[k]));
      g.strokeStyle=c;g.lineWidth=1.45;g.stroke();
      g.lineTo(xLeft+W,top);g.lineTo(xLeft,top);g.fillStyle=c+'1a';g.fill();
    }
    const x=X(dist(selected));
    line(g,x,top-6,x,bottom+1,accent,1.7);
    dot(g,x,Y(peaks[selected]),4,'#274582');dot(g,x,Y(averages[selected]),4,orange);
    const dt=nice(last/(W/88));
    for(let d=0;d<last;d+=dt){
      if(X(d)>xLeft+W-75)break;
      if(d&&X(d)<xLeft+45)continue;
      g.textAlign=d?'center':'left';g.fillStyle=muted;g.fillText(d/1000+(d?'':tr(' км')),X(d),h-8);
    }
    g.textAlign='right';g.fillStyle=muted;g.fillText(fmt(last/1000,2)+tr(' км'),xLeft+W,h-8);
    $('marker').textContent=fmt(dist(selected)/1000,3)+tr(' км · в среднем ')+fmt(averages[selected],2)+tr(' м · максимум ')+fmt(peaks[selected],2)+tr(' м');
    long.setAttribute('aria-valuenow',selected);long.setAttribute('aria-valuetext',$('marker').textContent);
  }
  function longitudinal(){
    const g=ctx(profile),w=profile.clientWidth,h=profile.clientHeight;
    const top=17,bottom=h-22,last=dist(n-1);
    const X=i=>xLeft+(w-xLeft-xRight)*dist(i)/last,Y=z=>top+(bottom-top)*(zmax-z)/(zmax-zmin);
    g.textAlign='right';g.font='12px system-ui, sans-serif';g.fillStyle=muted;
    for(const z of [zmin,(zmin+zmax)/2,zmax]){
      line(g,xLeft,Y(z),w-xRight,Y(z));g.fillText(fmt(z,0)+(z===zmax?tr(' м'):''),xLeft-5,Y(z));
    }
    const stride=Math.max(1,Math.floor(n/w/5));
    for(const kind of [0,1]){
      g.beginPath();
      for(let i=0;i<n;i+=stride)g.lineTo(X(i),Y(kind?surface(i):at(i,3)));
      g.lineTo(X(n-1),Y(kind?surface(n-1):at(n-1,3)));
      g.strokeStyle=kind?'#21788e':'#94764e';g.lineWidth=kind?2:1.15;g.stroke();
      if(kind===0){
        g.lineTo(X(n-1),bottom);g.lineTo(X(0),bottom);g.closePath();
        g.fillStyle='#a5916324';g.fill();
      }
    }
    const x=X(selected);
    line(g,x,top-3,x,bottom,accent,1.5);dot(g,x,Y(surface(selected)),4,orange);
    g.fillStyle=muted;g.textAlign='left';g.fillText(tr('0 км'),xLeft,h-8);
    g.textAlign='center';g.fillText(fmt(last/2000,1),X(Math.floor(n/2)),h-8);
    g.textAlign='right';g.fillText(fmt(last/1000,2)+tr(' км'),w-xRight,h-8);
    $('banks').textContent=tr('Вода ')+fmt(surface(selected),2)+tr(' м · берега выше оси, Л / П ')+signed(at(selected,4))+' / '+signed(at(selected,5))+tr(' м');
  }
  let urlTimer;
  function syncUrl(){
    // Debounce continuous scrubbing: browsers throttle frequent history writes.
    clearTimeout(urlTimer);
    urlTimer=setTimeout(()=>{
      const params=new URLSearchParams({lang,s:dist(selected),j:j+1,e:epoch,layer:layerKeys[layer]});
      if(!$('routeBanks').checked)params.set('banks','0');
      if(scale<=minimum*1.01)params.set('view','river');
      if(location.search!=='?'+params)history.replaceState(null,'','?'+params);
    },120);
  }
  function refresh(){
    const i=selected,d=dist(i),lon=at(i,0),lat=at(i,1),q=grade(i);
    clock();
    if(document.activeElement!==$('distance'))$('distance').value=fmt(d/1000,3);
    $('coords').textContent=lat.toFixed(6)+tr('° с. ш.  ·  ')+lon.toFixed(6)+tr('° в. д. ↗');
    $('coords').href='https://www.openstreetmap.org/?mlat='+lat+'&mlon='+lon+'#map=18/'+lat+'/'+lon;
    $('course').textContent=i>=split?tr('Илеть')+' · '+fmt((d-ilet.mouth)/1000,3)+tr(' км'):tr('Юшут');
    $('history').hidden=i>=split;
    $('gameLevel').hidden=i<split;
    $('width').textContent=fmt(width(i),2)+tr(' м');
    $('flux').textContent=fmt(discharge(i),2)+tr(' м³/с');
    $('dem').textContent=tr('Рельеф на оси ')+fmt(at(i,3))+
      (i<split?tr(' м · ширина на старте ')+fmt(at(i,2),2):'')+tr(' м');
    $('quality').innerHTML='<i class="chip" style="--color:'+layers[2].palette[q]+'"></i>'+tr('Ширина · ')+grades[q];
    const site=structureAt(i);
    $('structure').value=[...$('structure').options].some(o=>o.value&&+o.value===i)?i:'';
    $('obstacle').hidden=!site;
    if(site){
      const description=site.type==='mill'?tr('Гряда, понижение шириной ')+fmt(site.slotWidth)+tr(' м и сваи справа'):
        tr('Створ моста, опоры поперёк потока');
      $('obstacle').textContent=site.type==='pontoon'?tr('Понтон, стационарные опоры не заданы.'):
        description+tr('. По сценарию ')+site.centres.length+' × '+fmt(site.diameter,2)+tr(' м.');
    }
    $('prev').disabled=i===0;$('next').disabled=i===n-1;
    crossSection();summary();longitudinal();depthCourse();queueMap();syncUrl();
  }
  function pick(i,k){
    selected=clamp(i,0,n-1);if(k!=null)j=clamp(k,0,m-1);
    if(scale>minimum*1.01)centre();
    refresh();
  }
  function nearest(x,y){
    const wx=wX(x),wy=wY(y);
    let best=Infinity,i=0;
    for(let a=0;a<n;a++){
      const dx=wx-ex[a],dy=wy-ey[a],d=dx*dx+dy*dy;
      if(d<best){best=d;i=a;}
    }
    const offset=((wx-ex[i])*nx[i]+(wy-ey[i])*ny[i])/at(i,2);
    const k=width(i)*scale<16?Math.floor(m/2):strip(i,offset);
    const reach=showBanks()&&i>=route.first?route.outer(i,offset<0?0:1):edge(i,offset<0?0:m);
    return {i,k,offset,near:Math.sqrt(best)*scale<Math.max(14,Math.hypot(reach,meta.step*.5)*scale+3)};
  }
  function treeAt(x,y){
    if(!$('wood').checked)return null;
    let selectedTree=null,minimum=clamp(3+scale*50,3,9);
    for(const t of meta.wood){
      const i=t.i,f=fraction(i,t.j);
      const d=Math.hypot(x-mX(ex[i]+nx[i]*f),y-mY(ey[i]+ny[i]*f));
      if(d<minimum){selectedTree=t;minimum=d;}
    }
    return selectedTree;
  }
  function hover(x,y){
    const tip=$('tip'),pos=nearest(x,y),tree=treeAt(x,y),tent=showBanks()&&route.tentAt(x,y);
    if(!pos.near&&!tree&&!tent){tip.hidden=true;return;}
    const i=tent?tent.i:tree?tree.i:pos.i,k=tent?tent.k:tree?tree.j:pos.k,site=structureAt(i);
    tip.hidden=false;
    const thin=width(i)*scale<16&&!tree;
    const bedHint=()=>tr('Дно')+' '+signed(thin?average(i,0,m,bed):bed(i,k),0)+tr(' мм');
    const local=depth(i,k)?waterLabel(i,k)+' · '+fmt(speed(i,k),2)+tr(' м/с'):
      dryName(i,k)+(frame[base(i,k)]<0?' · '+signed(-frame[base(i,k)]/1000,2)+tr(' м'):'');
    tip.textContent=(tree?tr(tree.label)+' · ':site?tr(site.label)+' · ':'')+fmt(dist(i)/1000,3)+tr(' км · ')+
      (layer===3?bedHint():thin?tr('средняя ')+fmt(averages[i],2)+tr(' м · макс. ')+fmt(peaks[i],2)+tr(' м'):local);
    if(tent)tip.textContent=fmt(dist(i)/1000,3)+tr(' км · ')+tr('Чалка')+' · '+tr(k?'Правый берег':'Левый берег');
    else if(!tree&&showBanks()&&i>=route.first&&Math.abs(pos.offset)<=route.outer(i,pos.offset<0?0:1)&&
        (!thin||pos.offset<edge(i,0)||pos.offset>edge(i,m))){
      const bank=route.tip(i,k,pos.offset);
      if(pos.offset<edge(i,0)||pos.offset>edge(i,m))tip.textContent=fmt(dist(i)/1000,3)+tr(' км');
      tip.textContent+=' · '+tr('В игре')+' · '+bank;
    }
    tip.style.left=clamp(x+13,5,mapW-tip.offsetWidth-5)+'px';
    tip.style.top=clamp(y-tip.offsetHeight-8,5,mapH-tip.offsetHeight-5)+'px';
  }
  const methodColumns='curvature_inv_m,model,bend_estimate_m,radius_m,upstream_width_m,upstream_depth_m,anchor_station_m';
  function iletCurvature(i){
    const a=Math.max(split,i-4),b=Math.min(n-1,i+4),theta=at(b,9)-at(a,9);
    return Math.atan2(Math.sin(theta),Math.cos(theta))/(dist(b)-dist(a));
  }
  function modelRow(i){
    if(i>=split)return [iletCurvature(i),'ilet_seasonal','','','','',''];
    const code=method(i,1);
    return [method(i,0),['manning','maynord','altunin','maynord_lower_bound','structure'][code],
      ...[2,3,4,5,6].map(k=>code>0&&code<4?method(i,k).toFixed(4):'')];
  }
  function exportRiver(){
    const cols=Array.from({length:m},(_,i)=>'h'+(i+1)+'_m');
    const rows=['station_m,axis_lat,axis_lon,epoch,time_s,discharge_m3s,surface_m,width_m,left_toe_m,right_toe_m,mean_m,max_m,max_strip,left_mean_m,right_mean_m,'+methodColumns+','+cols.join(',')];
    for(let i=0;i<n;i++){
      const row=[dist(i).toFixed(3),at(i,1).toFixed(6),at(i,0).toFixed(6),epoch,elapsed(i),discharge(i).toFixed(3),
        surface(i).toFixed(4),width(i).toFixed(4),leftToe(i).toFixed(4),rightToe(i).toFixed(4),
        averages[i].toFixed(4),peaks[i].toFixed(3),peakStrips[i]+1,average(i,0,8).toFixed(4),average(i,9,m).toFixed(4),...modelRow(i)];
      for(let k=0;k<m;k++)row.push(depth(i,k).toFixed(3));
      rows.push(row.join(','));
    }
    download(rows,'river');
  }
  function exportSection(){
    const i=selected,s=dist(i),site=structureAt(i),rows=['station_m,axis_lat,axis_lon,epoch,time_s,cell_from_left,from_left_m,width_m,source,depth_m,along_ms,right_ms,speed_ms,surface_m,bed_m,bed_change_mm,discharge_m3s,structure_type,osm_id,open_fraction,strip_width_m,from_axis_m,depth_start_m,'+methodColumns+',surface_type,bar_height_m,spring_water_score,summer_water_score'];
    for(let k=0;k<m;k++){
      const p=base(i,k);
      const island=i>=split&&frame[p]===0;
      const elevation=i<split?initialLevels[3*i]-reference[p]/1000+bed(i,k)/1000:surface(i)-frame[p]/1000;
      const type=depth(i,k)>0?'water':i<split?'dry':island?'island':'bar';
      const score=season=>{const f=observation(i,k,season);return Number.isFinite(f)?f.toFixed(4):'';};
      rows.push([s.toFixed(3),at(i,1).toFixed(6),at(i,0).toFixed(6),epoch,elapsed(i),k+1,
        (centreOffset(i,k)-edge(i,0)).toFixed(3),width(i).toFixed(3),['MODEL','INTERPOLATED','S2_MIXED','S2_SINGLE','S2_CONFIRMED','OSM_BANKS'][grade(i)],
        depth(i,k).toFixed(3),frame[p+1]/1000,frame[p+2]/1000,speed(i,k).toFixed(3),
        surface(i).toFixed(3),island?'':elevation.toFixed(3),bed(i,k),discharge(i).toFixed(3),site?site.type:'',site?site.osm:'',site?openFraction(site,k).toFixed(5):'1',
        stripWidth(i,k).toFixed(4),centreOffset(i,k).toFixed(4),(Math.max(0,reference[p])/1000).toFixed(3),...modelRow(i),
        type,frame[p]<0?(-frame[p]/1000).toFixed(3):'',score(0),score(1)].join(','));
    }
    download(rows,Math.round(s)+'m');
  }
  function download(rows,key){
    const link=document.createElement('a');
    link.href=URL.createObjectURL(new Blob([rows.join('\r\n')+'\r\n'],{type:'text/csv;charset=utf-8'}));
    link.download=key==='river'?'yushut-ilet-e'+epoch+'.csv':selected>=split?'ilet-'+key+'-day'+day()+'.csv':'yushut-'+key+'-e'+epoch+'.csv';
    link.click();
    setTimeout(()=>URL.revokeObjectURL(link.href),3000);
  }
  function events(){
    $('export').onclick=exportSection;
    $('allCsv').onclick=exportRiver;
    $('distance').onchange=e=>{
      const t=e.target.value.trim().replace(',','.');
      pick(t&&Number.isFinite(+t)?stationByDistance(1000*+t):selected);
      e.target.value=fmt(dist(selected)/1000,3);focus();
    };
    $('distance').onkeydown=e=>{if(e.key==='Enter')e.target.blur();};
    function goToBank(i,k){
      stop();$('routeBanks').checked=true;pick(i,k);
      if(epoch===144){focus();syncUrl();}
      else setEpoch(144).then(()=>{if(selected===i){focus();syncUrl();}});
    }
    for(const button of document.querySelectorAll('[data-stop]'))button.onclick=()=>{
      const rows=route.stops[button.dataset.stop],i=rows.find(row=>row>selected)??rows[0];
      if(i!==undefined)goToBank(i,route.places.get(i)??Math.floor(m/2));
    };
    $('structure').onchange=()=>{
      const i=+$('structure').value,site=structureAt(i);
      if(route.places.has(i)){
        goToBank(i,route.places.get(i));
        return;
      }
      if(!site){pick(i,peakStrips[i]);focus();syncUrl();return;}
      $('tip').hidden=true;
      layer=1;legend();
      const k=Math.floor(m*(site.type==='mill'?site.slot:.5));
      pick(i,depth(i,k)>0?k:peakStrips[i]);focus();
    };
    for(const btn of document.querySelectorAll('[data-layer]'))btn.onclick=()=>{
      layer=+btn.dataset.layer;legend();queueMap();syncUrl();
    };
    $('routeBanks').onchange=()=>{$('tip').hidden=true;refresh();};
    $('wood').onchange=()=>{$('tip').hidden=true;queueMap();};
    $('fit').onclick=()=>{fit();syncUrl();};$('focus').onclick=()=>{focus();syncUrl();};
    $('in').onclick=()=>{centre();zoom(2.35);};$('out').onclick=()=>zoom(1/2.35);
    $('prev').onclick=()=>pick(selected-1);$('next').onclick=()=>pick(selected+1);
    $('epoch').oninput=e=>{stop();setEpoch(epochs[+e.target.value]);};
    $('play').onclick=()=>{
      if(timer){stop();return;}
      $('play').classList.add('playing');$('play').title=tr('Пауза');$('play').setAttribute('aria-label',tr('Пауза'));
      const tick=()=>{
        const k=epochs.indexOf(epoch);
        if(k===epochs.length-1&&+$('epoch').value===k){stop();return;}
        if(+$('epoch').value===k)setEpoch(epochs[k+1]);
      };
      timer=setInterval(tick,1500);setEpoch(epochs[(epochs.indexOf(epoch)+1)%epochs.length]);
    };
    const pos=(evt,elem)=>{const r=elem.getBoundingClientRect();return [evt.clientX-r.left,evt.clientY-r.top];};
    const pointers=new Map();
    let moved=false,origin,previous;
    function gesture(){
      const [a,b]=pointers.values();
      if(!b)return [a[0],a[1],0];
      return [(a[0]+b[0])/2,(a[1]+b[1])/2,Math.hypot(a[0]-b[0],a[1]-b[1])];
    }
    map.onpointerdown=e=>{
      if(e.button!==0)return;
      map.setPointerCapture(e.pointerId);pointers.set(e.pointerId,pos(e,map));
      moved=pointers.size>1;origin=previous=gesture();$('tip').hidden=true;
    };
    map.onpointermove=e=>{
      const p=pos(e,map);
      if(!pointers.has(e.pointerId)){if(e.pointerType==='mouse')hover(...p);return;}
      pointers.set(e.pointerId,p);const [x,y,d]=gesture();
      if(!moved&&Math.hypot(x-origin[0],y-origin[1])<4)return;
      moved=true;
      if(d&&previous[2])zoom(d/previous[2],previous[0],previous[1]);
      mx=clamp(mx-(x-previous[0])/scale,stationMin[0]-mapW*.3/scale,stationMax[0]+mapW*.3/scale);
      my=clamp(my-(y-previous[1])/scale,stationMin[1]-mapH*.3/scale,stationMax[1]+mapH*.3/scale);
      previous=[x,y,d];queueMap();
    };
    map.onpointerup=e=>{
      if(!pointers.delete(e.pointerId))return;
      if(pointers.size){previous=gesture();return;}
      if(!moved){
        const p=pos(e,map),loc=nearest(...p),tree=treeAt(...p),tent=showBanks()&&route.tentAt(...p);
        if(tent){goToBank(tent.i,tent.k);return;}
        if(showBanks()&&scale>.025&&Math.hypot(mX(bob[0])-p[0],mY(bob[1])-p[1])<10){
          goToBank(stationByDistance(105738),0);return;
        }
        if(!tree&&!loc.near)return;
        selected=tree?tree.i:loc.i;j=tree?tree.j:loc.k;
        refresh();
        if(e.pointerType!=='mouse'&&tree)hover(...p);
      }
    };
    map.onpointercancel=e=>{pointers.delete(e.pointerId);moved=true;if(pointers.size)previous=gesture();};
    map.onpointerleave=()=>{$('tip').hidden=true;};
    map.ondblclick=()=>{focus();syncUrl();};
    map.addEventListener('wheel',e=>{
      e.preventDefault();$('tip').hidden=true;zoom(Math.exp(clamp(-e.deltaY*.0035,-1,1)),...pos(e,map));
    },{passive:false});
    map.onkeydown=e=>{
      if(e.key==='+'||e.key==='=')$('in').click();
      else if(e.key==='-')$('out').click();
      else if(e.key==='Home')$('fit').click();else return;
      e.preventDefault();
    };
    for(const elem of [profile,long,cross,$('seasons')]){
      const change=e=>{
        const f=clamp((pos(e,elem)[0]-xLeft)/(elem.clientWidth-xLeft-xRight),0,1);
        if(elem===profile||elem===long)pick(stationByDistance(dist(n-1)*f));
        else {j=strip(selected,edge(selected,0)+f*width(selected));crossSection();queueMap();syncUrl();}
      };
      elem.onpointerdown=e=>{elem.setPointerCapture(e.pointerId);change(e);};
      elem.onpointermove=e=>{if(elem.hasPointerCapture(e.pointerId))change(e);};
      elem.onkeydown=e=>{
        if(!['ArrowRight','ArrowLeft'].includes(e.key))return;
        e.preventDefault();const d=e.key==='ArrowRight'?1:-1;
        if(elem===profile||elem===long)pick(selected+d);else pick(selected,j+d);
      };
    }
  }
  init().catch(fail);
})();
