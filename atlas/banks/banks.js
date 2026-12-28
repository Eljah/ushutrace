'use strict';
const {tr,unit,locale,suffix,banks,launch}=window.ushut.charts;

const $=id=>document.getElementById(id);
const query=new URLSearchParams(location.search);
const N=28052, M=17, ROW=160;
const epochs=[8,48,96], views=['bed','depth','speed'];
const cache=new Map();
let axis, index, section, selected=8, loading=0;
let epoch=epochs.find(n=>String(n)===query.get('e'))??48;
let view=views.includes(query.get('v'))?query.get('v'):'bed';
const fmt=(n,d=1)=>n.toLocaleString(locale,{minimumFractionDigits:d,maximumFractionDigits:d});
const signed=(n,d=1)=>(n>0?'+':'')+fmt(n,d);
const clamp=(n,lo,hi)=>Math.max(lo,Math.min(hi,n));
const station=i=>axis.getFloat32(i*16,true);

async function binary(file,bytes){
    const r=await fetch(file);
    if(!r.ok)throw Error(file+' HTTP '+r.status);
    const data=await r.arrayBuffer();
    if(data.byteLength!==N*bytes)throw Error('Unexpected profile size '+file);
    return new DataView(data);
}
function grids(n){
    if(!cache.has(n)){
        cache.set(n,Promise.all([binary('b'+n+'.bin',ROW),binary('../bends/e'+n+'.bin',4*M)])
            .then(([moving,fixed])=>({moving,fixed})).catch(e=>{cache.delete(n);throw e}));
    }
    return cache.get(n);
}

// Positions measured from the OSM axis, positive to the right looking downstream.
// Internal cell boundaries do not move. Outer strips extend to the displaced toes.
function readSection({moving,fixed},i){
    const width=axis.getFloat32(16*i+4,true), curvature=axis.getFloat32(16*i+8,true);
    const a=i*ROW, dx=width/M;
    const [left,right,topLeft,topRight,level,deltaLevel]=Array.from({length:6},(_,j)=>moving.getFloat32(a+68+j*4,true));
    const lo=-width/2-left, hi=width/2+right;
    function strip(j,free){
        const offset=(free?a:i*4*M)+4*j, src=free?moving:fixed;
        const min=free&&j===0?lo:(j-M/2)*dx;
        const max=free&&j===M-1?hi:(j+1-M/2)*dx;
        return {
            min,max,x:(min+max)/2,
            depth:src.getInt16(offset,true)/1000, speed:src.getInt16(offset+2,true)/1000,
            // Changes in bed elevation are stored directly in mm, even when a strip dries.
            bed:moving.getInt16(a+(free?92:126)+2*j,true)
        };
    }
    const profile=free=>Array.from({length:M},(_,j)=>strip(j,free));
    return {s:station(i),width,curvature,left,right,topLeft,topRight,level,deltaLevel,lo,hi,
        moving:profile(true),fixed:profile(false),data:moving};
}
function distance(m,sign=false,base=Math.abs(m)){
    const [scale,unit]=base>=.1?[100,tr('см')]:[1000,tr('мм')];
    const a=Math.abs(m)*scale;
    if(!a)return '0 '+unit;
    if(a<.01)return tr(sign?(m<0?'от −0,01 до 0':'от 0 до +0,01'):'<0,01')+' '+unit;
    return (sign?signed:fmt)(m*scale,a<10?2:1)+' '+unit;
}
function retreatRow(title,a,b){
    const base=Math.max(a,b);
    return `<tr><td>${title}</td><td>${distance(a,false,base)}</td><td>${distance(b,false,base)}</td></tr>`;
}

function describe(updateUrl=true){
    const {s,width,curvature:k,left,right,topLeft,topRight,level,deltaLevel}=section;
    const curved=Math.abs(k)>1e-9;
    $('km').value=fmt(s/1000,3);
    $('prev').disabled=index===0;
    $('next').disabled=index===N-1;
    $('line').value=index;
    $('line').setAttribute('aria-valuetext',$('km').value+unit('км'));
    $('turn').textContent=tr(curved?(k>0?'Правый поворот':'Левый поворот'):'Прямой участок');
    banks(curved,k>0);
    $('width').textContent=fmt(width+left+right,2)+unit('м');
    $('banks').innerHTML=retreatRow(tr('Подошва'),left,right)+retreatRow(tr('Бровка'),topLeft,topRight);
    $('critical').hidden=s!==108960;
    $('limit').hidden=Math.max(left,right,topLeft,topRight)<.149999*width;
    $('widening').textContent=tr('Начальная ширина по подошве {0} м.',fmt(width,2))+' '+
        (left+right===0?tr('Ширина не изменилась.'):tr('Расширение на {0}.',distance(left+right)));
    $('stage').innerHTML=`<tr><td>${tr('От начала расчёта')}</td><td>${distance(level,true)}</td></tr>
        <tr><td>${tr('Относительно закреплённых берегов')}</td><td>${distance(deltaLevel,true)}</td></tr>`;
    document.querySelectorAll('[data-s]').forEach(b=>b.setAttribute('aria-pressed',+b.dataset.s===s));
    document.querySelectorAll('[data-e]').forEach(b=>b.setAttribute('aria-pressed',+b.dataset.e===epoch));
    document.querySelectorAll('[data-view]').forEach(b=>b.setAttribute('aria-pressed',b.dataset.view===view));
    const url='?s='+Math.round(s)+'&e='+epoch+(view==='bed'?'':'&v='+view)+suffix;
    if(updateUrl&&location.search!==url)history.replaceState(null,'',url);
}

function pick(j){
    selected=clamp(j,0,M-1);
    launch(section.s,selected);
    const point='?s='+Math.round(section.s)+'&j='+(selected+1)+suffix;
    $('bends').href='../bends/'+point+'&e='+epoch;
    $('atlas').href='../'+point+'&layer=speed';
    const m=section.moving[selected], f=section.fixed[selected];
    const digits=view==='bed'?0:3, suffixUnit=unit({bed:'мм',speed:'м/с',depth:'м'}[view]);
    function value(cell){
        if(view!=='bed'&&!cell.depth)return tr('Сухо');
        return (view==='bed'?signed:fmt)(cell[view],digits)+suffixUnit;
    }
    $('strip').textContent=tr('Полоса {0} из {1}',selected+1,M);
    $('offset').textContent=Math.abs(m.x)<1e-7?tr('Ось русла'):tr(m.x<0?'{0} м левее оси':'{0} м правее оси',fmt(Math.abs(m.x),2));
    $('mobile').textContent=value(m);
    $('fixed').textContent=value(f);
    $('diff').textContent=view==='speed'&&(!m.depth||!f.depth)?'—':signed(m[view]-f[view],digits)+suffixUnit;
    $('plot').setAttribute('aria-valuenow',selected+1);
    $('plot').setAttribute('aria-valuetext',tr('{0}, подвижные берега {1}, закреплённые {2}',$('strip').textContent,value(m),value(f)));
    $('cursor').setAttribute('x',x(m.min));
    $('cursor').setAttribute('width',x(m.max)-x(m.min));
    const info={
        bed:'Столбцы показывают изменение высоты дна при подвижных берегах. Ноль — начальная отметка дна каждой полосы.',
        depth:'Глубина от поверхности воды до дна. Уровень воды в двух расчётах может отличаться.',
        speed:'Модуль средней по глубине скорости потока. В сухой полосе сравнение скоростей недоступно.'
    };
    const edge=(selected===0&&section.left>0)||(selected===M-1&&section.right>0);
    $('comment').textContent=tr(info[view])+(edge?' '+tr('У края изменились ширина и центр полосы. Сравнение здесь приближённое.'):'');
}

function x(d){
    return 49+($('plot').clientWidth-58)*(d-section.lo)/(section.hi-section.lo);
}
function label(x,y,text,anchor='middle'){
    return `<text x="${x}" y="${y}" text-anchor="${anchor}">${text}</text>`;
}
function draw(){
    const {moving,fixed}=section, svg=$('plot'), w=svg.clientWidth,h=svg.clientHeight;
    if(w<100||h<100)return;
    const bed=view==='bed', depth=view==='depth', top=21,bottom=h-26;
    const vals=[...moving,...fixed].map(c=>c[view]);
    const max=Math.max(...vals,0),min=Math.min(...vals,0);
    const raw=Math.max(bed?1:.01,(max-min)/4);
    const ten=Math.pow(10,Math.floor(Math.log10(raw)));
    const step=[1,2,5,10].find(n=>n*ten>=raw)*ten;
    const high=Math.max(1,Math.ceil(max/step)),low=bed?Math.min(-1,Math.floor(min/step)):0;
    function y(v){
        const t=(v/step-low)/(high-low);
        return depth?top+t*(bottom-top):bottom-t*(bottom-top);
    }
    const dry=moving.some(c=>!c.depth), fixedDry=fixed.some(c=>!c.depth);
    svg.setAttribute('viewBox',`0 0 ${w} ${h}`);
    let html=`<defs><pattern id="hatch" width="5" height="5" patternUnits="userSpaceOnUse">
        <path d="M0 5L5 0" stroke="#d3c3a4"/></pattern></defs>`;
    html+=label(42,11,tr(bed?'мм':depth?'м':'м/с'),'end');
    if(depth)html+=`<rect x="49" y="${top}" width="${w-58}" height="${bottom-top}" fill="#f3eee2"/>`;
    const points=rows=>rows.map(c=>x(c.x)+','+y(c[view])).join(' ');
    if(!bed){
        html+=`<polygon fill="${depth?'#c7e6df':'#e3f0e8'}" points="${x(moving[0].x)},${y(0)} ${points(moving)} ${x(moving[M-1].x)},${y(0)}"/>`;
    }
    for(let k=low;k<=high;k++){
        const yy=y(k*step);
        html+=`<path d="M49 ${yy}H${w-9}" class="${k?'guide':'axis'}"/>`;
        html+=label(41,yy+4,fmt(k*step,bed?0:step<.1?2:1),'end');
    }
    html+=`<rect id="cursor" y="${top}" height="${bottom-top}" fill="#133e3d" fill-opacity=".07" stroke="#769b8d" stroke-dasharray="3 2"/>`;
    for(const c of moving){
        const bar=x(c.max)-x(c.min);
        if(bed)html+=`<rect x="${x(c.min)+bar*.07}" y="${Math.min(y(0),y(c.bed))}" width="${bar*.86}" height="${Math.abs(y(0)-y(c.bed))}" rx="1.5" fill="${c.bed>0?'var(--sand)':'var(--wash)'}"/>`;
    }
    if(!bed)html+=`<polyline fill="none" stroke="var(--wash)" stroke-width="3" points="${points(moving)}"/>`;
    html+=`<polyline fill="none" stroke="#3e4842" stroke-width="1.8" stroke-dasharray="5 4" points="${points(fixed)}"/>`;
    for(const c of fixed)html+=`<circle cx="${x(c.x)}" cy="${y(c[view])}" r="2.4" fill="${c.depth?'#fffefa':'#3e4842'}" stroke="#3e4842" stroke-width="1.4"/>`;
    for(const c of moving)if(!c.depth)html+=`<rect x="${x(c.min)}" y="${top}" width="${x(c.max)-x(c.min)}" height="${bottom-top}" fill="url(#hatch)"/>`;
    html+=label(49,h-5,fmt(section.lo,2)+unit('м'),'start')+label(x(0),h-5,tr('ось'))+label(w-9,h-5,'+'+fmt(section.hi,2)+unit('м'),'end');
    svg.innerHTML=html;
    $('legend').innerHTML=(bed?'<span class="sand">'+tr('Намыв')+'</span><span>'+tr('Размыв')+'</span>':'<span>'+tr('Подвижные берега')+'</span>')+
        '<span class="dash">'+tr('Закреплённые берега')+'</span>'+
        (dry?'<span class="dry">'+tr('Сухо при подвижных берегах')+'</span>':'')+
        (fixedDry?'<span class="dot">'+tr('Сухо при закреплённых')+'</span>':'');
    pick(selected);
}

const count=101;
const first=()=>clamp(index-50,0,N-count);
function drawNeighbours(){
    const {data}=section, svg=$('near'), w=svg.clientWidth, h=svg.clientHeight;
    if(w<100||h<100)return;
    const origin=first(), bw=(w-73)/count, mid=(h-18)/2;
    const pairs=Array.from({length:count},(_,j)=>[68,72].map(p=>data.getFloat32((origin+j)*ROW+p,true)));
    const peak=Math.max(0,...pairs.flat());
    const X=j=>64+bw*(j+.5);
    $('range').textContent=fmt(station(origin)/1000,3)+'–'+fmt(station(origin+count-1)/1000,3)+unit('км');
    svg.setAttribute('viewBox',`0 0 ${w} ${h}`);
    let html=`<path class="guide" d="M64 18H${w-9}M64 ${2*mid-18}H${w-9}"/>`;
    html+=label(55,22,distance(peak),'end')+label(55,2*mid-14,distance(peak),'end');
    html+=label(55,mid-18,tr('Левый'),'end')+label(55,mid+26,tr('Правый'),'end');
    html+=`<rect x="${X(index-origin)-bw/2}" y="12" width="${bw}" height="${2*mid-24}" fill="#dee6dd"/>`;
    pairs.forEach(([l,r],j)=>{
        const delta=peak?(mid-18)/peak:0;
        const a=X(j)-bw*.45;
        html+=`<rect x="${a}" width="${bw*.9}" y="${mid-l*delta}" height="${l*delta}" fill="var(--wash)"/>
            <rect x="${a}" width="${bw*.9}" y="${mid}" height="${r*delta}" fill="var(--sand)"/>`;
    });
    if(!peak)html+=label((w+55)/2,mid-16,tr('Подошва не сместилась'));
    html+=`<path class="axis" d="M64 ${mid}H${w-9}"/>
        <path d="M${X(index-origin)} 9V${2*mid-8}" stroke="var(--pine)" stroke-width="1.5"/>
        <circle cx="${X(index-origin)}" cy="${mid}" r="4" fill="var(--pine)" stroke="#fffefa"/>`;
    html+=label(64,h-4,tr('Выше по течению'),'start')+label(w-9,h-4,tr('Ниже →'),'end');
    for(let j=0;j<count;j++){
        const [l,r]=pairs[j];
        html+=`<rect x="${X(j)-bw/2}" width="${bw}" y="5" height="${2*mid-10}" fill="transparent">
            <title>${tr('{0} км · слева {1} · справа {2}',fmt(station(origin+j)/1000,3),distance(l),distance(r))}</title></rect>`;
    }
    svg.innerHTML=html;
}

function download(){
    const {s,width,moving,fixed,left,right,topLeft,topRight,level,deltaLevel}=section;
    const rows=['station_m,hours,strip,initial_width_m,left_toe_m,right_toe_m,left_crest_m,right_crest_m,stage_change_m,stage_vs_fixed_m,moving_x_m,moving_depth_m,moving_speed_ms,moving_bed_change_mm,fixed_x_m,fixed_depth_m,fixed_speed_ms,fixed_bed_change_mm'];
    for(let j=0;j<M;j++){
        const a=moving[j], b=fixed[j];
        rows.push([s,epoch/2,j+1,width,left,right,topLeft,topRight,level,deltaLevel,
            a.x,a.depth,a.speed,a.bed,b.x,b.depth,b.speed,b.bed].join(','));
    }
    const link=document.createElement('a');
    link.href=URL.createObjectURL(new Blob([rows.join('\n')+'\n'],{type:'text/csv;charset=utf-8'}));
    link.download=`yushut-${Math.round(s)}m-${epoch/2}h.csv`;
    link.click();
    setTimeout(()=>URL.revokeObjectURL(link.href),1000);
}

let frames;
function move(i,updateUrl=true){
    index=clamp(i,0,N-1);
    section=readSection(frames,index);
    describe(updateUrl);
    draw();
    drawNeighbours();
}
function jump(m){
    if(!Number.isFinite(m))m=station(index);
    // The final interval along the axis is shorter than the nominal five metres.
    move(m>=(station(N-1)+station(N-2))/2 ? N-1 : Math.round(m/5));
}
function status(message){
    $('load').hidden=!message;
    $('load').textContent=message;
}
async function choose(n){
    const id=++loading;
    if(!cache.has(n))status(tr('Загрузка профилей…'));
    try{
        const next=await grids(n);
        if(id!==loading)return;
        frames=next;
        epoch=n;
        status('');
        move(index);
    }catch(e){
        if(id===loading)status(tr('Не удалось загрузить данные. Выбери срок ещё раз.'));
        console.error(e);
    }
}
function inspect(e){
    const rect=$('plot').getBoundingClientRect(), px=e.clientX-rect.left;
    const j=section.moving.findIndex(c=>px<x(c.max));
    pick(j<0?M-1:j);
}
async function init(){
    [axis,frames]=await Promise.all([binary('../bends/axis.bin',16),grids(epoch)]);
    $('content').hidden=false;
    status('');
    index=0;
    jump(Number(query.get('s')||109615));
    const gap=j=>Math.abs(section.moving[j][view]-section.fixed[j][view]);
    const strip=+query.get('j');
    pick(Number.isInteger(strip)&&strip>=1&&strip<=M?strip-1:section.moving.reduce((best,_,j)=>gap(j)>gap(best)?j:best,selected));
    $('prev').onclick=()=>move(index-1);
    $('next').onclick=()=>move(index+1);
    $('line').oninput=()=>move(+$('line').value,false);
    $('line').onchange=()=>describe();
    $('km').onchange=()=>jump(1000*Number($('km').value.trim().replace(',','.')));
    $('km').onkeydown=e=>{if(e.key==='Enter')$('km').blur()};
    $('csv').onclick=e=>{e.preventDefault();download()};
    $('plot').onpointerdown=inspect;
    $('plot').onpointermove=e=>{if(e.pointerType==='mouse'||e.buttons)inspect(e)};
    $('plot').onkeydown=e=>{
        const dest={ArrowLeft:selected-1,ArrowRight:selected+1,Home:0,End:M-1};
        if(e.key in dest){pick(dest[e.key]);e.preventDefault()}
    };
    $('near').onclick=e=>{
        const rect=$('near').getBoundingClientRect();
        const j=Math.floor(count*(e.clientX-rect.left-64)/(rect.width-73));
        if(j>=0&&j<count)move(first()+j);
    };
    document.querySelectorAll('[data-s]').forEach(b=>b.onclick=()=>jump(+b.dataset.s));
    document.querySelectorAll('[data-e]').forEach(b=>{b.disabled=false;b.onclick=()=>choose(+b.dataset.e)});
    document.querySelectorAll('[data-view]').forEach(b=>b.onclick=()=>{view=b.dataset.view;describe();draw()});
    new ResizeObserver(()=>{draw();drawNeighbours()}).observe($('plot'));
}
init().catch(e=>{status(tr('Ошибка загрузки профилей. Обнови страницу.'));console.error(e)});
