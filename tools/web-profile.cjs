// Usage: node tools/web-profile.cjs path/to/unpacked/ushu-web (including WEB-INF).
// Test-only probes in memory: 60 Hz simulation, fixed route, count the real
// WebGL submissions, warmed CPU replay skips driver calls after init.
const {chromium}=require('playwright'),fs=require('fs'),path=require('path'),http=require('http'),assert=require('assert');
const root=path.resolve(process.argv[2]),cache=fs.readdirSync(root+'/ushu').find(x=>x.endsWith('.cache.js'));
const table=fs.readFileSync(root+'/WEB-INF/deploy/ushu/symbolMaps/'+cache.replace('.cache.js','.symbolMap'),'utf8');
const syms=new Map(table.split('\n').map(r=>{const [fn,id]=r.split(',');return [(id||'').split('(')[0].replace('ru.eljah.ushu.',''),fn]}));
function g(k){let id=syms.get('UshuGame::'+k);assert(id,k);return id}
// FLEET_BOTS=1, 3 or 7 selects the staggered start at Mochalishche.
const bots=Number(process.env.FLEET_BOTS||0);
assert([0,1,3,7].includes(bots),'FLEET_BOTS must be 0, 1, 3 or 7');
function patch(js){
  let hooks={'UshuGame::$render':'total','UshuGame::$update':'update','RiverView::$draw':'scene','UshuGame::$hud':'hud','MayBanks::$ground':'land','MayBanks::$canopy':'trees','MayBanks::$shoreline':'rim','RiverView::$surface':'water','Raft::$draw':'raft','Windfall::$low':'logs','Windfall::$high':'upper','RiverView::$motes':'motes','UshuGame::$create':'create','MayBanks::$survey':'survey'};
  if(bots){
    delete hooks['Raft::$draw'];
    hooks['Raft::$fleet']='raft';
  }
  for(let [key,label] of Object.entries(hooks)){
    let id=syms.get(key);if(!id)continue;
    let start=js.indexOf('function '+id+'(');if(start<0)continue;
    let i=js.indexOf('{',start),end=js.indexOf(String.raw`}\n`,i);
    assert(i>0&&end>i&&end-i<12000,key);
    let f=js.slice(i+1,end);
    let pre='',post='';
    if(label==='total'){
      pre='if(!$wnd.runner){$wnd.runner=()=>'+id+'(a);$wnd.pose=()=>[a.'+g('page')+',a.'+g('race')+'.'+syms.get('Race::station')+'];} if($wnd.hold)return; a.'+g('demo')+'=true;'+(syms.has('UshuGame::waiting')?'a.'+g('waiting')+'=false;':'');
      const fixed=f.replace(/\$wnd[.]Math[.]min\(0[.]1,[\w.\$]+\)/,'1/60');
      assert.notStrictEqual(fixed,f);f=fixed;
      post='$wnd.afterFrame()';
    }
    js=js.slice(0,i+1)+pre+'var __old=$wnd.stage,__t=$wnd.performance.now();$wnd.stage=\''+label+'\';try{'+f+'}finally{$wnd.measure(\''+label+'\',__t);$wnd.stage=__old;'+post+'}'+js.slice(end);
  }
  return js;
}
const modified=patch(fs.readFileSync(root+'/ushu/'+cache,'utf8'));
const server=http.createServer((req,res)=>{
 const u=new URL(req.url,'http://localhost').pathname.replace(/^\/ushutrace\//,'');const file=path.resolve(root,u||'index.html');
 if(!file.startsWith(root+'/')||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);res.end();return;}
 res.setHeader('Content-Type',({'.css':'text/css','.webp':'image/webp','.mp3':'audio/mpeg','.js':'application/javascript','.html':'text/html','.svg':'image/svg+xml','.png':'image/png','.jpg':'image/jpeg','.txt':'text/plain; charset=utf-8'})[path.extname(file)]||'application/octet-stream');
 if(file.endsWith(cache))res.end(modified);else fs.createReadStream(file).pipe(res);
});
function init(){
 window.stage='outside';window.rec={};window.samples=[];window.measure=(name,start)=>{rec[name]=(rec[name]||0)+performance.now()-start};
 window.afterFrame=()=>{rec.end=performance.now();samples.push(rec);window.rec={};if(pose()[0]!==4)window.samples=[];else if(samples.length>=3)window.hold=true;};
 const gl=WebGLRenderingContext.prototype;
 for(let name of ['drawElements','drawArrays','bufferSubData','bufferData','texImage2D','useProgram','uniform1f','uniform2f','uniform4f','uniformMatrix4fv','bindTexture']){
   const real=gl[name];gl[name]=function(...args){
     rec[name]=(rec[name]||0)+1;
     if(name==='drawElements'||name==='drawArrays'){
       let n=args[name==='drawElements'?1:2];rec.tris=(rec.tris||0)+n/3;
       rec['tris_'+stage]=(rec['tris_'+stage]||0)+n/3;
       rec['calls_'+stage]=(rec['calls_'+stage]||0)+1;
     }
     if(name==='bufferSubData'||name==='bufferData'){
       let size=args[name==='bufferData'?1:2];rec.bytes=(rec.bytes||0)+(size.byteLength||0);
     }
     return real.apply(this,args);
   };
 }
 window.bench=(n)=>{
    // Disable GL submissions while keeping Java/JS animation, queue construction, sorting,
    // typed-array copies, camera motion and all world and contact calculations.
    for(let key of ['drawElements','drawArrays','bufferSubData','bufferData','uniform1f','uniform2f','uniform3f','uniform4f','uniformMatrix4fv','uniform1i','bindTexture','activeTexture','bindBuffer','enableVertexAttribArray','disableVertexAttribArray','vertexAttribPointer','useProgram','clear','clearColor','depthFunc','depthMask','enable','disable','blendFuncSeparate'])gl[key]=()=>{};
    window.afterFrame=()=>{samples.push(rec);window.rec={}};
    window.hold=false;window.samples=[];let start=performance.now();
    for(let i=0;i<n;i++)runner();
    window.hold=true;return {elapsed:performance.now()-start,pose:pose(),samples:samples};
 }
}
function report(frames){
 let out={};for(let key of Object.keys(Object.assign({},...frames))){
  let vals=frames.map(r=>r[key]||0).sort((a,b)=>a-b),n=vals.length;
  out[key]=[vals[Math.floor(n*.5)],vals[Math.floor(n*.9)],vals.reduce((a,b)=>a+b,0)/n].map(x=>+x.toFixed(3));
 }
 return out;
}
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,executablePath:process.env.CHROMIUM_PATH||undefined,args:['--disable-dev-shm-usage','--ignore-gpu-blocklist','--enable-webgl','--enable-unsafe-swiftshader','--use-gl=angle','--use-angle=swiftshader','--mute-audio']});
 try{
 const page=await browser.newPage({viewport:{width:960,height:540}});
 page.on('pageerror',err=>console.error(err.message));page.on('console',msg=>{if(msg.type()==='error')console.error(msg.text().slice(0,200))});
 await page.addInitScript(init);
 const route=bots?'fleet&mode=river&bots='+bots:'bends&bend=4&mode=play';
 await page.goto('http://127.0.0.1:'+server.address().port+'/ushutrace/?view='+route+'&lang=ru&weather=sun');
 await page.waitForFunction(()=>!!window.pose,null,{timeout:100000});if(await page.evaluate(()=>pose()[0]===11))await page.keyboard.press('Enter');
 await page.waitForFunction(()=>window.hold===true,null,{timeout:100000});
 let first=await page.evaluate(()=>[pose(),samples]);
 console.log('initial',JSON.stringify(first[0]),first[1][0].end,first[1][0].create);
 assert.equal(first[0][0],4);assert(Math.abs(first[0][1]-(bots?0:349))<.2,'unexpected start');
 if(bots)assert(first[1][2].calls_raft>0,'missing fleet profile');
 console.log('gpu',JSON.stringify(first[1][2]));
 const last=await page.evaluate(n=>bench(n),Number(process.env.STEPS||960));
 console.log('cpu',last.elapsed,last.pose, JSON.stringify(report(last.samples.slice(Math.floor(last.samples.length/3)))));
 }finally{await browser.close();server.close();}
})().catch(err=>{console.error(err);process.exit(1)});
