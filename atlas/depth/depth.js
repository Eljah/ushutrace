'use strict';
const {tr,unit,locale,suffix,banks,launch}=window.ushut.charts;
(() => {
  const $=id=>document.getElementById(id), map=$('map'), plot=$('plot');
  const fmt=(v,p=2)=>v.toFixed(p).replace('.',locale==='en-GB'?'.':','), clamp=(a,b,c)=>Math.max(b,Math.min(c,a));
  const seedNames=['Без поправки','Умеренная','Сильная'].map(name=>tr(name));
  const query=new URLSearchParams(location.search), stages=[...document.querySelectorAll('[data-stage]')];
  const frames=new Map(), relief=new Image(), bands=17;
  let meta,comparison,n,geo,axis,east,south,nx,ny,spanX,spanY,extent;
  let selected,strip=8,stage,seed,current,start,pending,ticket=0;
  let cx,cy,scale,fitScale,w,h,mapQueued=false;
  const at=(i,k)=>geo[i*11+k], dist=i=>axis[i*4], B=i=>axis[i*4+1];
  const index=s=>clamp(Math.round(s/meta.step),0,n-1);
  const depth=(f,i,j)=>f.pairs[(i*bands+j)*2]/1000;
  const speed=(f,i,j)=>f.pairs[(i*bands+j)*2+1]/1000;
  // Coordinates relative to the unchanged OSM axis. Only the two edge strips expand.
  const edge=(f,i,k)=>B(i)*(k/bands-.5)+(k===0?-f.toe[2*i]:k===bands?f.toe[2*i+1]:0);
  const mid=(f,i,j)=>(edge(f,i,j)+edge(f,i,j+1))/2;
  const width=(f,i)=>edge(f,i,bands)-edge(f,i,0);
  const band=(i,y)=>clamp(Math.floor((y/B(i)+.5)*bands),0,bands-1);
  function mean(f,i,from=0,to=bands){
    let sum=0;
    for(let j=from;j<to;j++)sum+=depth(f,i,j)*(edge(f,i,j+1)-edge(f,i,j));
    return sum/(edge(f,i,to)-edge(f,i,from));
  }
  function peak(f,i){
    let j=0;
    for(let k=1;k<bands;k++)if(depth(f,i,k)>depth(f,i,j))j=k;
    return j;
  }
  async function read(path){
    const r=await fetch(path);
    if(!r.ok)throw Error(path+' · HTTP '+r.status);
    return r;
  }
  async function binary(path,Type,size){
    const buf=await (await read(path)).arrayBuffer();
    if(buf.byteLength!==size*Type.BYTES_PER_ELEMENT)throw Error(tr('Неверный размер файла')+' '+path);
    if(new Uint8Array(new Uint16Array([1]).buffer)[0])return new Type(buf);
    const dv=new DataView(buf),a=new Type(size);
    for(let i=0;i<size;i++)a[i]=Type===Int16Array?dv.getInt16(2*i,true):dv.getFloat32(4*i,true);
    return a;
  }
  function frame(k,t){
    const key=k+'-'+t;
    if(!frames.has(key))frames.set(key,Promise.all([binary(key+'.bin',Int16Array,n*bands*2),binary(key+'.toe',Float32Array,n*2)])
      .then(([pairs,toe])=>({pairs,toe})).catch(err=>{frames.delete(key);throw err;}));
    return frames.get(key);
  }
  function message(s){
    $('status').textContent=s;
    $('status').hidden=!s;
  }
  async function choose(t,k){
    const token=++ticket;pending=t;
    message(tr('Загружаем профили…'));
    try{
      const all=await Promise.all([frame(0,t),frame(1,t),frame(2,t),frame(k,'start')]);
      if(token!==ticket)return;
      start=all.pop();current=all;stage=t;seed=k;
      $('seed').selectedIndex=k;
      for(const b of stages)b.setAttribute('aria-pressed',String(b.dataset.stage===t));
      $('startKey').hidden=t==='start';
      const first=$('view').hidden;
      message('');$('view').hidden=false;
      if(first){fit();focus();}
      update();
    }catch(err){
      if(token!==ticket)return;
      message(tr('Ошибка загрузки.')+' '+err.message);
      if(current){$('seed').selectedIndex=seed;pending=stage;}
    }
  }
  function canvas(el){
    const ratio=Math.min(devicePixelRatio||1,2);
    el.width=Math.round(el.clientWidth*ratio);el.height=Math.round(el.clientHeight*ratio);
    const g=el.getContext('2d');
    g.scale(ratio,ratio);g.textBaseline='middle';g.font='12px system-ui';g.lineJoin='round';g.lineCap='round';
    return g;
  }
  function line(g,x,y,u,v,color,lw=1){
    g.beginPath();g.moveTo(x,y);g.lineTo(u,v);g.strokeStyle=color;g.lineWidth=lw;g.stroke();
  }
  function dot(g,x,y,r=5){
    g.beginPath();g.arc(x,y,r,0,2*Math.PI);g.fillStyle='#ec6029';g.fill();
    g.lineWidth=2;g.strokeStyle='white';g.stroke();
  }
  function section(){
    const g=canvas(plot), f=current[seed], i=selected;
    const W=plot.clientWidth,H=plot.clientHeight;
    let max=0;
    for(const a of [...current,start])max=Math.max(max,depth(a,i,peak(a,i)));
    max=Math.max(.2,Math.ceil(max*5)/5);
    const X=y=>38+(y-edge(f,i,0))/width(f,i)*(W-45), Y=d=>14+d/max*(H-29);
    g.fillStyle='#f4eddc';g.fillRect(38,14,W-45,H-29);
    function trace(a,initial){
      g.beginPath();
      for(let j=0;j<bands;j++)g.lineTo(X(mid(a,i,j)),Y(depth(a,i,j)));
      g.lineWidth=initial?2:3;g.strokeStyle=initial?'#a24522':'#087d72';
      g.setLineDash(initial?[5,5]:[]);g.stroke();g.setLineDash([]);
      if(!initial){
        g.lineTo(X(mid(a,i,bands-1)),14);g.lineTo(X(mid(a,i,0)),14);
        g.fillStyle='#a0e2d798';g.fill();
      }
    }
    trace(f,false);
    for(let k=0;k<=4;k++){
      const z=k*max/4;
      line(g,38,Y(z),W-7,Y(z),k?'#275e5036':'#237f82');
      g.textAlign='right';g.fillStyle='#44675d';g.fillText(k?fmt(z):'0'+unit('м'),32,Y(z));
    }
    if(stage!=='start')trace(start,true);
    for(let j=0;j<bands;j++){
      const x=X(mid(f,i,j)),y=Y(depth(f,i,j));
      g.beginPath();g.arc(x,y,2.7,0,Math.PI*2);g.fillStyle='#006b60';g.fill();
    }
    const x=X(mid(f,i,strip)),y=Y(depth(f,i,strip));
    line(g,x,10,x,H-9,'#c45a29',1.5);dot(g,x,y);
    // Label the sample, keeping the text clear of the scale and plot edges.
    const tx=clamp(x,78,W-47),ty=y>51?y-22:y+22;
    g.textAlign='center';g.font='bold 13px system-ui';
    g.fillStyle='#113f3d';g.beginPath();g.roundRect(tx-36,ty-11,72,22,6);g.fill();
    g.fillStyle='white';g.fillText(fmt(depth(f,i,strip),3)+unit('м'),tx,ty);
    $('sample').textContent='№ '+(strip+1)+'  ·  '+fmt(depth(f,i,strip),3)+unit('м');
    plot.setAttribute('aria-valuenow',strip+1);
    plot.setAttribute('aria-valuetext',tr('Полоса {0}, глубина {1} м',strip+1,fmt(depth(f,i,strip),3)));
  }
  function update(){
    const f=current[seed],i=selected,d=dist(i),k=axis[4*i+2],right=k>0,bend=Math.abs(k)*B(i)>=.1;
    const stats=comparison.stages[stage];
    const j=peak(f,i),p=depth(f,i,j),a=mean(f,i,0,8),b=mean(f,i,9,17);
    const delta=right?a-b:b-a;
    $('km').value=fmt(d/1000,3);$('range').value=i;
    $('up').disabled=i===0;$('down').disabled=i===n-1;
    $('jump').value=[...$('jump').options].find(o=>o.value&&index(+o.value)===i)?.value||'';
    $('reach').textContent=bend?tr(right?'Правый поворот':'Левый поворот')+' · R ≈ '+fmt(1/Math.abs(k),0)+unit('м'):tr('Слабый изгиб');
    banks(bend,right,true);
    $('width').textContent=fmt(width(f,i))+unit('м');
    $('strip').textContent=tr('Полоса {0} слева',strip+1);
    $('offset').textContent=fmt(mid(f,i,strip)-edge(f,i,0))+unit('м');
    $('depth').textContent=fmt(depth(f,i,strip),3)+unit('м');
    $('speed').textContent=fmt(speed(f,i,strip))+unit('м/с');
    const meanText=!bend?tr('Средняя глубина {0} м.',fmt(mean(f,i))):
      Math.abs(delta)<.0005?tr('В среднем снаружи и внутри глубины одинаковы.'):
      tr(delta>0?'В среднем снаружи глубже на {0} см.':'В среднем снаружи мельче на {0} см.',fmt(Math.abs(delta)*100,1));
    $('summary').textContent=tr('Максимум {0} м в полосе {1}.',fmt(p,3),j+1)+' '+meanText;
    $('when').textContent=fmt(d/1000,3)+unit('км')+' · '+stats.hours+unit('ч');
    $('differences').textContent=tr('Расход в створе {0} м³/с. Поправка на кривизну задаёт асимметрию только на старте. Один цикл длится {1} ч.',fmt(at(i,7)),comparison.hoursPerCycle);
    $('first').textContent=tr(bend?(right?'Лев. · внеш.':'Лев. · внутр.'):'Слева');
    $('second').textContent=tr(bend?(right?'Пр. · внутр.':'Пр. · внеш.'):'Справа');
    $('chosen').textContent='№ '+(strip+1);
    $('results').innerHTML=current.map((a,j)=>'<tr'+(j===seed?' class="active"':'')+'><td>'+seedNames[j]+'</td>'+
      [mean(a,i,0,8),mean(a,i,9,17),depth(a,i,peak(a,i)),depth(a,i,strip)].map(x=>'<td>'+fmt(x,3)+'</td>').join('')+'</tr>').join('');
    $('global').textContent=tr('На {0} % из {1} створов с устойчивым поворотом внешняя половина глубже. Среднеквадратическая разница глубин по всей сетке между вариантами без поправки и со сильной асимметрией — {2} см.',
      fmt(stats.outerPercent[seed]),comparison.stable.toLocaleString(locale),fmt(stats.rmsCm[1]));
    const s=Math.round(d);
    launch(d,strip);
    $('osm').href='https://www.openstreetmap.org/#map=18/'+at(i,1)+'/'+at(i,0);
    $('atlas').href='../?s='+s+'&layer=depth&j='+(strip+1)+suffix;$('banks').href='../banks/?s='+s+'&e=48'+suffix;
    const url='?s='+s+'&seed='+seed+'&stage='+stage+'&j='+(strip+1)+suffix;
    if(location.search!==url)history.replaceState(null,'',url);
    $('tip').hidden=true;
    section();redraw();
  }
  function csv(){
    const i=selected, rows=['station_m,axis_lat,axis_lon,discharge_m3s,stage,hours,seed,strip_1_based,from_axis_m,width_m,depth_m,speed_ms'];
    for(const [k,f] of current.entries())for(let j=0;j<bands;j++)rows.push([
      dist(i),at(i,1),at(i,0),at(i,7),stage,comparison.stages[stage].hours,k,j+1,mid(f,i,j).toFixed(4),
      (edge(f,i,j+1)-edge(f,i,j)).toFixed(4),depth(f,i,j),speed(f,i,j)].join(','));
    const link=document.createElement('a');
    link.href=URL.createObjectURL(new Blob([rows.join('\r\n')+'\r\n'],{type:'text/csv;charset=utf-8'}));
    link.download='yushut-'+Math.round(dist(i))+'m-'+stage+'.csv';
    link.click();setTimeout(()=>URL.revokeObjectURL(link.href),3000);
  }
  const colors=['a8ebd1','4fccbf','0f93ad','276399','30377c','301449'].map(v=>[0,2,4].map(i=>parseInt(v.slice(i,i+2),16)));
  const ramp=Array.from({length:251},(_,i)=>{
    const a=Math.min(4,Math.floor(i/50)),r=i/50-a;
    return 'rgb('+colors[a].map((c,j)=>Math.round(c*(1-r)+colors[a+1][j]*r)).join(',')+')';
  });
  const color=z=>ramp[clamp(Math.round(z*100),0,250)];
  const X=x=>(x-cx)*scale+w/2,Y=y=>(y-cy)*scale+h/2;
  function redraw(){
    if(mapQueued||!current)return;
    mapQueued=true;
    requestAnimationFrame(()=>{mapQueued=false;draw();});
  }
  function draw(){
    const g=canvas(map), f=current[seed], thin=scale<.32;
    if(relief.naturalWidth){
      g.globalAlpha=.65;g.drawImage(relief,X(0),Y(0),spanX*scale,spanY*scale);g.globalAlpha=1;
    }
    const stride=Math.max(1,Math.floor(.9/(scale*meta.step))),pad=40*scale+12;
    // Draw the 17 strips at full width. On the overview show a widened, mean-coloured line.
    for(let a=0;a<n-1;a+=stride){
      const b=Math.min(n-1,a+stride),x=X(east[a]),y=Y(south[a]),u=X(east[b]),v=Y(south[b]);
      if(Math.max(x,u)<-pad||Math.min(x,u)>w+pad||Math.max(y,v)<-pad||Math.min(y,v)>h+pad)continue;
      if(thin){line(g,x,y,u,v,color(mean(f,a)),Math.max(3.7,width(f,a)*scale));continue;}
      const ax=nx[a]*scale,ay=ny[a]*scale,bx=nx[b]*scale,by=ny[b]*scale;
      for(let j=0;j<bands;j++){
        const l=edge(f,a,j),r=edge(f,a,j+1),L=edge(f,b,j),R=edge(f,b,j+1);
        g.beginPath();g.moveTo(x+l*ax,y+l*ay);g.lineTo(u+L*bx,v+L*by);
        g.lineTo(u+R*bx,v+R*by);g.lineTo(x+r*ax,y+r*ay);g.closePath();
        g.fillStyle=g.strokeStyle=color((depth(f,a,j)+depth(f,b,j))*.5);g.lineWidth=.75;g.fill();g.stroke();
      }
    }
    function label(t,x,y){
      g.textAlign='center';g.fillStyle='#113f3d';g.lineWidth=4;g.strokeStyle='#faf9ec';
      g.strokeText(t,x,y);g.fillText(t,x,y);
    }
    g.font='bold 12px system-ui';
    const i=selected,x=X(east[i]),y=Y(south[i]),a=nx[i]*scale,b=ny[i]*scale;
    $('sample').hidden=thin||x<0||x>w||y<0||y>h;
    if(thin){
      for(const [s,t] of [[0,'Исток'],[98685,'Мочалище'],[121105,'Мельница'],[dist(n-1),'Илеть']]){
        const m=index(s);label(tr(t),X(east[m]),Y(south[m])-9);
      }
      dot(g,x,y,6);
    }else{
      for(const s of meta.structures){
        const ix=s.i,ox=X(east[ix]),oy=Y(south[ix]);
        if(ox<-pad||ox>w+pad||oy<-pad||oy>h+pad)continue;
        for(const c of s.centres){
          const p=(c-.5)*B(ix)*scale;
          g.beginPath();g.arc(ox+nx[ix]*p,oy+ny[ix]*p,Math.max(2,s.diameter*scale*.5),0,Math.PI*2);
          g.fillStyle='#3f3030';g.fill();
        }
      }
      const l=edge(f,i,0),r=edge(f,i,bands),z=mid(f,i,strip);
      line(g,x+l*a,y+l*b,x+r*a,y+r*b,'white',3.8);
      line(g,x+l*a,y+l*b,x+r*a,y+r*b,'#cf5426',1.8);
      dot(g,x+z*a,y+z*b);
      if(width(f,i)*scale>30){
        label(tr('Л'),x+(l-13/scale)*a,y+(l-13/scale)*b);
        label(tr('П'),x+(r+13/scale)*a,y+(r+13/scale)*b);
        // Direction of flow, in screen coordinates (y points south).
        g.save();g.translate(x,y);g.rotate(at(i,9));
        for(const [c,weight] of [['white',4],['#195555',2]]){
          line(g,0,-10,0,-32,c,weight);line(g,0,-32,5,-26,c,weight);line(g,0,-32,-5,-26,c,weight);
        }
        g.restore();
      }
    }
    const baseStep=10**Math.floor(Math.log10(98/scale)),len=[5,2,1].find(q=>q*baseStep*scale<=98)*baseStep;
    line(g,14,h-14,14+len*scale,h-14,'white',4);line(g,14,h-14,14+len*scale,h-14,'#113f3d',2);
    label(len>=1000?len/1000+unit('км'):len+unit('м'),14+len*scale/2,h-28);label(tr('С ↑'),w-30,h-20);
    $('in').disabled=scale>=32;$('out').disabled=scale<=fitScale;
    $('help').textContent=tr(thin?'Цвет — средняя глубина. Приблизь, чтобы увидеть полосы.':'Нажми на реку. Стрелка показывает течение.');
  }
  function centre(){cx=east[selected];cy=south[selected];redraw();}
  function resize(){
    w=map.clientWidth;h=map.clientHeight;
    fitScale=Math.min((w-76)/(extent[1]-extent[0]),(h-90)/(extent[3]-extent[2]));
  }
  function fit(){
    resize();scale=fitScale;cx=(extent[0]+extent[1])/2;cy=(extent[2]+extent[3])/2;redraw();
  }
  function focus(){scale=clamp(Math.min(w,h)/(4.2*B(selected)),fitScale,32);centre();}
  function zoom(f,x=w/2,y=h/2){
    const old=scale;scale=clamp(old*f,fitScale,32);
    if(scale===fitScale){fit();return;}
    cx+=(x-w/2)*(1/old-1/scale);cy+=(y-h/2)*(1/old-1/scale);redraw();
  }
  function nearest(x,y){
    const wx=cx+(x-w/2)/scale,wy=cy+(y-h/2)/scale;
    let best=Infinity,i=0;
    for(let a=0;a<n;a++){
      const d=(east[a]-wx)**2+(south[a]-wy)**2;
      if(d<best){i=a;best=d;}
    }
    const z=(wx-east[i])*nx[i]+(wy-south[i])*ny[i],f=current[seed];
    return {i,j:scale<.32?8:band(i,z),near:Math.sqrt(best)*scale<=Math.max(12,
      Math.hypot(edge(f,i,z<0?0:bands),meta.step/2)*scale+2)};
  }
  function pick(i,j=strip,center=true){
    selected=clamp(i,0,n-1);strip=clamp(j,0,bands-1);
    if(center)centre();
    update();
  }
  function events(){
    for(const b of stages)b.onclick=()=>choose(b.dataset.stage,$('seed').selectedIndex);
    $('seed').onchange=e=>choose(pending,e.target.selectedIndex);
    $('up').onclick=()=>pick(selected-1);$('down').onclick=()=>pick(selected+1);
    $('range').oninput=e=>pick(+e.target.value);
    $('km').onchange=e=>{
      const text=e.target.value.trim().replace(',','.');
      pick(text&&Number.isFinite(+text)?index(1000*+text):selected);
    };
    $('km').onkeydown=e=>{if(e.key==='Enter')e.target.blur();};
    $('jump').onchange=e=>{if(e.target.value){pick(index(+e.target.value),8);focus();}};
    $('csv').onclick=csv;
    $('in').onclick=()=>{centre();zoom(2);};$('out').onclick=()=>zoom(.5);
    $('fit').onclick=fit;$('focus').onclick=focus;
    const pos=(e,el)=>[e.clientX-el.getBoundingClientRect().left,e.clientY-el.getBoundingClientRect().top];
    const pointers=new Map();
    let prev,moved;
    function gesture(){
      const [a,b]=pointers.values();
      return b?[(a[0]+b[0])/2,(a[1]+b[1])/2,Math.hypot(a[0]-b[0],a[1]-b[1])]:[...a,0];
    }
    const tip=$('tip');
    map.onpointerdown=e=>{
      if(e.button!==0)return;
      map.setPointerCapture(e.pointerId);
      pointers.set(e.pointerId,pos(e,map));prev=gesture();moved=pointers.size>1;tip.hidden=true;
    };
    map.onpointermove=e=>{
      const p=pos(e,map);
      if(!pointers.has(e.pointerId)){
        const {i,j,near}=nearest(...p),f=current[seed];
        tip.hidden=!near;if(!near)return;
        tip.textContent=fmt(dist(i)/1000,3)+unit('км')+' · '+(scale<.32?tr('в среднем')+' '+fmt(mean(f,i)):fmt(depth(f,i,j),3))+unit('м');
        tip.style.left=clamp(p[0]+11,3,w-tip.offsetWidth-4)+'px';tip.style.top=Math.max(4,p[1]-tip.offsetHeight-10)+'px';
        return;
      }
      pointers.set(e.pointerId,p);const [x,y,d]=gesture();
      if(!moved&&Math.hypot(x-prev[0],y-prev[1])<4)return;
      moved=true;if(d&&prev[2])zoom(d/prev[2],prev[0],prev[1]);
      cx=clamp(cx-(x-prev[0])/scale,extent[0],extent[1]);cy=clamp(cy-(y-prev[1])/scale,extent[2],extent[3]);
      prev=[x,y,d];redraw();
    };
    map.onpointercancel=map.onpointerup=e=>{
      if(!pointers.delete(e.pointerId))return;
      if(pointers.size){prev=gesture();return;}
      if(!moved&&e.type==='pointerup'){
        const p=nearest(...pos(e,map));if(p.near){pick(p.i,p.j,false);if(scale<.32)focus();}
      }
    };
    map.onpointerleave=()=>{tip.hidden=true;};
    map.ondblclick=focus;
    map.addEventListener('wheel',e=>{
      e.preventDefault();tip.hidden=true;
      zoom(Math.exp(clamp(-e.deltaY*.003,-1,1)),...pos(e,map));
    },{passive:false});
    map.onkeydown=e=>{
      if(e.key==='+'||e.key==='=')zoom(2);else if(e.key==='-')zoom(.5);
      else if(e.key==='ArrowRight')pick(selected+1);else if(e.key==='ArrowLeft')pick(selected-1);else return;
      e.preventDefault();
    };
    function cursor(e){
      const u=(pos(e,plot)[0]-38)/(plot.clientWidth-45),f=current[seed];
      pick(selected,band(selected,edge(f,selected,0)+width(f,selected)*u),false);
    }
    plot.onpointerdown=e=>{plot.setPointerCapture(e.pointerId);cursor(e);};
    plot.onpointermove=e=>{if(plot.hasPointerCapture(e.pointerId))cursor(e);};
    plot.onkeydown=e=>{
      if(e.key==='ArrowLeft'||e.key==='ArrowRight'){
        e.preventDefault();pick(selected,strip+(e.key==='ArrowRight'?1:-1),false);
      }
    };
    new ResizeObserver(()=>{
      if(!current)return;
      if(scale===fitScale)fit();else resize();
      section();redraw();
    }).observe(map);
  }
  async function init(){
    [meta,comparison]=await Promise.all(['../data/meta.json','comparison.json'].map(async p=>(await read(p)).json()));
    n=meta.n;if(comparison.sections!==n||meta.across!==bands)throw Error(tr('Размеры расчётной сетки не совпадают'));
    [geo,axis]=await Promise.all([binary('../data/river.bin',Float32Array,n*11),binary('../bends/axis.bin',Float32Array,n*4)]);
    const [west,lower,right,north]=meta.bounds,kx=111320*Math.cos((north+lower)*Math.PI/360);
    spanX=kx*(right-west);spanY=111320*(north-lower);
    east=new Float64Array(n);south=new Float64Array(n);nx=new Float64Array(n);ny=new Float64Array(n);
    for(let i=0;i<n;i++){
      east[i]=(at(i,0)-west)*kx;south[i]=(north-at(i,1))*111320;
      nx[i]=Math.cos(at(i,9));ny[i]=Math.sin(at(i,9));
    }
    extent=[Math.min(...east),Math.max(...east),Math.min(...south),Math.max(...south)];
    relief.onload=redraw;relief.src='../data/relief.jpg';
    selected=index(query.has('s')&&Number.isFinite(+query.get('s'))?+query.get('s'):108960);
    if(query.has('j')&&Number.isInteger(+query.get('j')))strip=clamp(+query.get('j')-1,0,bands-1);
    $('range').max=n-1;
    for(const site of meta.structures)$('jump').add(new Option(fmt(dist(site.i)/1000,3)+' · '+tr(site.label),dist(site.i)));
    const k=['0','1','2'].includes(query.get('seed'))?+query.get('seed'):1;
    $('seed').selectedIndex=k;
    await choose(stages.some(b=>b.dataset.stage===query.get('stage'))?query.get('stage'):'final',k);
    events();
  }
  init().catch(err=>message(tr('Не удалось открыть атлас.')+' '+err.message));
})();
