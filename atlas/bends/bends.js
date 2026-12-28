'use strict';
const {tr,unit,locale,suffix,banks,launch}=window.ushut.charts;
const $=id=>document.getElementById(id), query=new URLSearchParams(location.search);
const epochs=[0,8,48,96], grids=new Map();
const fmt=(v,places=1)=>v.toLocaleString(locale,{minimumFractionDigits:places,maximumFractionDigits:places});
const stations=28052, cells=17, base=0;
let epoch=epochs.find(v=>String(v)===query.get('e')) ?? 8;
let axis, rows, index, request=0;
let strip=Number.isInteger(+query.get('j'))&&+query.get('j')>0&&+query.get('j')<=cells?+query.get('j')-1:8;
async function data(url){
    const response=await fetch(url);
    if(!response.ok)throw Error(url);
    return response;
}
async function grid(e){
    const b=await (await data('e'+e+'.bin')).arrayBuffer();
    if(b.byteLength!==stations*cells*4)throw Error('grid');
    return new DataView(b);
}
function series(e,field){
    const start=4*cells*index+2*field;
    return Array.from({length:cells},(_,j)=>grids.get(e).getInt16(start+j*4,true)/1000);
}
function field(n){return axis.getFloat32(index*16+4*n,true)}
function setDistance(m){
    if(!Number.isFinite(m))m=111670;
    const last=axis.getFloat32((stations-1)*16,true);
    index=m>=(last+5*(stations-2))/2 ? stations-1 : Math.max(0,Math.round(m/5));
    render();
}
function plot(depth,speed,initialD,initialV){
    const small=matchMedia('(max-width: 555px)').matches;
    const x=j=>68+(j+.5)*38;
    let svg='<rect x="68" y="168" width="646" height="188" fill="#f2eee2" rx="4"/>';
    function trace(values,initial,zero,height,colour,water){
        const limit=Math.max(.2,Math.ceil(5*Math.max(...values,...initial))/5);
        const y=v=>zero+height*v/limit;
        const coords=a=>a.map((v,j)=>x(j)+','+y(v).toFixed(2)).join(' ');
        if(water)svg+='<polygon points="'+x(0)+','+zero+' '+coords(values)+' '+x(16)+','+zero+'" fill="#c8e8df"/>';
        for(const k of [0,.5,1]){
            if(k===0&&!water)continue;
            const yy=y(k*limit);
            svg+='<path d="M68 '+yy+'h646" stroke="'+(k===0?'#6ba29b':'#b8ccc3')+'" stroke-width="1.5"/>';
            svg+='<text x="58" y="'+(yy+7)+'" text-anchor="end" font-size="'+(small?25:18)+'" fill="'+colour+'">'+fmt(k*limit)+'</text>';
        }
        if(epoch!==base)svg+='<polyline points="'+coords(initial)+'" fill="none" stroke="#647c77" stroke-width="2.5" stroke-dasharray="7 6"/>';
        svg+='<polyline points="'+coords(values)+'" fill="none" stroke="'+colour+'" stroke-linejoin="round" stroke-width="3.6"/>';
        values.forEach((v,j)=>{svg+='<circle cx="'+x(j)+'" cy="'+y(v)+'" r="3.8" fill="'+colour+'"/>'});
    }
    trace(depth,initialD,168,174,'#147567',true);
    trace(speed,initialV,168,-142,'#b54d26',false);
    svg+='<path d="M391 15V356" stroke="#637f78" stroke-dasharray="4 6"/>';
    for(let j=0;j<cells;j++){
        svg+='<rect data-strip="'+j+'" x="'+(68+38*j)+'" y="12" width="38" height="345" fill="'+(j===strip?'#f49b383d':'transparent')+'" style="cursor:pointer"><title>' +tr('Ячейка')+' '+(j+1)+' · '+fmt(speed[j],3)+unit('м/с')+' · '+fmt(depth[j],3)+unit('м')+'</title></rect>';
    }
    $('plot').innerHTML=svg;
    $('plot').setAttribute('aria-valuenow',strip+1);
    launch(field(0),strip);
    document.querySelector('.key span:last-child').hidden=epoch===base;
}
function summary(){
    const r=rows.find(v=>+v.epoch===epoch), group=$('group').value, method=$('method').value;
    const get=k=>+r[group+'_'+k];
    $('n').textContent=tr('{0} створов · {1} · доля створов, где с внешней стороны…',fmt(get('n'),0),epoch===0?tr('начальные условия'):tr('{0} ч расчёта',epoch/2));
    const metrics=[['быстрее течение','speed_ms_outer_gt_fraction'],['больше глубина','depth_m_outer_gt_fraction'],
        ['больше уклон',method+'_slope_m_m_outer_gt_fraction'],
        ['все три сразу',method==='margin'?'outer_joint_fraction':'outer_joint_zero_shore_fraction']];
    $('shares').innerHTML=metrics.map(([label,key])=>{
        const percent=get(key)*100;
        if(!Number.isFinite(percent))throw Error(key);
        return tr(label)+'<b>'+fmt(percent,2)+' %</b><i style="--p:'+percent+'%"></i>';
    }).map(html=>'<div>'+html+'</div>').join('');
}
function render(){
    const s=field(0), width=field(1), k=field(2), stable=!!field(3), curved=Math.abs(k)>1e-9;
    const strong=Math.abs(k)*width>=.1;
    $('km').value=fmt(s/1000,3);
    $('line').value=index;
    $('prev').disabled=index===0;
    $('next').disabled=index===stations-1;
    $('turn').textContent=tr(curved?(k>0?'Правый поворот':'Левый поворот'):'Прямой участок');
    banks(curved,k>0);
    $('width').textContent=fmt(width)+unit('м');
    $('type').textContent=curved?tr(stable?'Устойчивый изгиб':strong?'Переходный изгиб':'Слабый изгиб')+' · '+tr('радиус')+' '+fmt(1/Math.abs(k),0)+unit('м'):tr('Внешняя сторона не определена');
    const depth=series(epoch,0), speed=series(epoch,1);
    plot(depth,speed,series(base,0),series(base,1));
    const mean=a=>[0,9].map(start=>a.slice(start,start+8).reduce((v,w)=>v+w,0)/8);
    const margin=$('method').value==='margin', dx=width/cells;
    const slope=margin?[(depth[3]-depth[0])/(3*dx),(depth[13]-depth[16])/(3*dx)]:[depth[2]/(2.5*dx),depth[14]/(2.5*dx)];
    const table=[['Скорость, м/с',mean(speed)],['Глубина, м',mean(depth)],['Уклон, м/м',slope]];
    $('values').innerHTML=table.map(([label,pair])=>'<tr><td>'+tr(label)+'</td>'+pair.map((v,i)=>
        '<td class="'+(+v.toFixed(3)>+pair[1-i].toFixed(3)?'best':'')+'">'+fmt(v,3)+'</td>').join('')+'</tr>').join('');
    $('detail').textContent=tr('Слева и справа по ходу течения. Скорость и глубина усреднены по 8 ячейкам с каждой стороны. Средняя ячейка исключена.');
    $('explain').textContent=tr(margin?'Считаем, насколько дно опускается к середине русла. Минус означает, что у края глубже. Откос от суши до первой ячейки в сетку не попадает.':'Предполагаем нулевую глубину у кромки воды. Тогда уклон определяется глубиной в третьей ячейке. Это допущение, измерений берега здесь нет.');
    $('atlas').href='../?s='+Math.round(s)+'&layer=speed&j='+(strip+1)+suffix;
    $('banks').href='../banks/?s='+Math.round(s)+'&e='+(epoch||8)+'&j='+(strip+1)+suffix;
    history.replaceState(null,'','?s='+Math.round(s)+'&e='+epoch+'&j='+(strip+1)+suffix);
    document.querySelectorAll('[data-s]').forEach(b=>b.setAttribute('aria-pressed',+b.dataset.s===s));
    document.querySelectorAll('[data-e]').forEach(b=>b.setAttribute('aria-pressed',+b.dataset.e===epoch));
    summary();
}
function message(text){
    $('load').hidden=!text;
    $('load').textContent=text;
}
async function choose(n){
    const id=++request;
    if(!grids.has(n))message(tr('Загрузка поперечников…'));
    try{
        if(!grids.has(n))grids.set(n,await grid(n));
        if(id!==request)return;
        epoch=n;
        message('');
        render();
    }catch(e){if(id===request)message(tr('Не удалось загрузить профиль. Выберите время ещё раз.'));console.error(e)}
}
async function init(){
    const [b,csv,zero,selected]=await Promise.all([data('axis.bin').then(r=>r.arrayBuffer()),data('bend-game.csv').then(r=>r.text()),grid(0),epoch?grid(epoch):null]);
    if(b.byteLength!==16*stations)throw Error('axis');
    axis=new DataView(b);
    const [keys,...lines]=csv.trim().split(/\r?\n/).map(line=>line.split(','));
    rows=lines.map(values=>Object.fromEntries(keys.map((k,i)=>[k,values[i]])));
    grids.set(0,zero);
    if(selected)grids.set(epoch,selected);
    $('reach').hidden=$('all').hidden=false;
    setDistance(Number(query.get('s')||111670));
    message('');
    $('plot').onclick=e=>{
        const cell=e.target.closest('[data-strip]');
        if(cell){strip=+cell.dataset.strip;render();}
    };
    $('plot').onkeydown=e=>{
        if(e.key!=='ArrowRight'&&e.key!=='ArrowLeft')return;
        e.preventDefault();
        strip=Math.max(0,Math.min(cells-1,strip+(e.key==='ArrowRight'?1:-1)));
        render();
    };
    $('line').oninput=()=>{index=+$('line').value;render()};
    $('prev').onclick=()=>{if(index>0)index--;render()};
    $('next').onclick=()=>{if(index<stations-1)index++;render()};
    $('km').onchange=()=>setDistance(1000*Number($('km').value.trim().replace(',','.')));
    $('km').onkeydown=e=>{if(e.key==='Enter')$('km').blur()};
    document.querySelectorAll('[data-s]').forEach(b=>b.onclick=()=>setDistance(+b.dataset.s));
    matchMedia('(max-width: 555px)').addEventListener('change',render);
    document.querySelectorAll('[data-e]').forEach(b=>{b.disabled=false;b.onclick=()=>choose(+b.dataset.e)});
    $('group').onchange=summary;
    $('method').onchange=render;
}
document.querySelectorAll('[data-e]').forEach(b=>b.disabled=true);
init().catch(e=>{message(tr('Ошибка загрузки данных. Обновите страницу.'));console.error(e)});
