// Usage: node tools/web-forest.cjs web/target/site
// Verify Web Audio playback in the compiled game from the 241 m launch.
// Observe media, gains, panners and decoded buffers without changing the mix.
const {chromium}=require('playwright'),path=require('path'),assert=require('assert'),fs=require('fs'),http=require('http');
const root=path.resolve(process.argv[2]||'web/target/site');
const bots=Number(process.env.FLEET_BOTS||0);
assert([0,1,3,7].includes(bots),'FLEET_BOTS must be 0, 1, 3 or 7');
const server=http.createServer((req,res)=>{
 const u=new URL(req.url,'http://localhost').pathname.replace(/^\/ushutrace\//,'');const file=path.resolve(root,u||'index.html');
 if(!file.startsWith(root+'/')||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);res.end();return;}
 res.setHeader('Content-Type',({'.css':'text/css','.webp':'image/webp','.mp3':'audio/mpeg','.js':'application/javascript','.html':'text/html','.svg':'image/svg+xml','.png':'image/png','.jpg':'image/jpeg','.txt':'text/plain; charset=utf-8'})[path.extname(file)]||'application/octet-stream');
 fs.createReadStream(file).pipe(res);
});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,executablePath:process.env.CHROMIUM_PATH||undefined,args:['--disable-dev-shm-usage','--ignore-gpu-blocklist','--enable-webgl','--enable-unsafe-swiftshader','--use-gl=angle','--use-angle=swiftshader']});
 try{
 const page=await browser.newPage({viewport:{width:640,height:360}});
 page.on('console',m=>{if(m.type()==='error')console.log('console',m.text().slice(0,180))});
 page.on('pageerror',e=>console.log('err',e.message.slice(0,230)));
 page.on('response',r=>{if(r.status()>=400)console.log('HTTP',r.status(),r.url())});
 page.setDefaultTimeout(+process.env.WAIT||50000);
 const assets=Object.fromEntries(fs.readdirSync(root+'/assets/assets').filter(s=>s.endsWith('.mp3')).map(s=>[fs.statSync(root+'/assets/assets/'+s).size,s.split('-')[0]]));
 for(const n of ['river','paddle','splash','spring','squirrel','beaver','raven','woodpecker'])
   assert(Object.values(assets).includes(n),'missing '+n+'.mp3 in built assets');
 const errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 page.on('response',r=>{if(r.status()>=400)errors.push(r.url())});
 await page.addInitScript(assets=>{
   const qa=top.qaForest??=( { buffers:new WeakMap(),targets:new WeakMap(),channel:new WeakMap(),tracks:{},seen:{},bytes:[] } );
   const dec=BaseAudioContext.prototype.decodeAudioData;
   BaseAudioContext.prototype.decodeAudioData=function(bytes,yes,no){
    const length=bytes.byteLength;
    return dec.call(this,bytes,buffer=>{qa.buffers.set(buffer,assets[length]||String(length));qa.bytes.push([assets[length],length]);yes?.(buffer);},no);
   };
   const conn=AudioNode.prototype.connect;
   AudioNode.prototype.connect=function(n,...args){qa.targets.set(this,n);return conn.call(this,n,...args)};
   const link=AudioContext.prototype.createMediaElementSource;
   AudioContext.prototype.createMediaElementSource=function(m){const src=link.call(this,m);qa.channel.set(m,src);return src;};
   function monitor(n,node,media){
     if(!n||!node)return;
     if(n==='paddle'&&node.playbackRate.value<.97)n='rival';
     let gain,pan,s=node;
     for(let i=0;s&&i<6;i++){
      if(!gain&&s.gain)gain=s.gain;
      if(!pan&&s.pan)pan=s.pan;
      s=qa.targets.get(s);
     }
     qa.seen[n]=(qa.seen[n]||0)+1;
     // A slow WebGL frame can occupy the main thread for the entire clip.
     // If the analyser missed every sample, observe the next actual stroke.
     const prior=qa.tracks[n];
     if(prior&&(!prior.ended||prior.peak>.0001||!['paddle','rival'].includes(n)))return;
     const trace=qa.tracks[n]={start:performance.now(),duration:node.buffer?.duration,gain:gain?.value,pan:pan?.value,peak:0,panMin:1,panMax:-1,maxGain:0,state:node.context.state,matched:!!gain};
     const analyzer=node.context.createAnalyser();
     analyzer.fftSize=1024; conn.call(node,analyzer);
     const samples=new Float32Array(1024);
     const timer=setInterval(()=>{
       if(media){trace.paused=media.paused;trace.elapsed=media.currentTime;trace.loop=media.loop;}
       if(!media&&performance.now()-trace.start>node.buffer?.duration*970){trace.ended=true;clearInterval(timer);try{node.disconnect(analyzer)}catch{}return;}
       if(pan){trace.panMin=Math.min(trace.panMin,pan.value);trace.panMax=Math.max(trace.panMax,pan.value);}
       if(gain){trace.lastGain=gain.value;trace.maxGain=Math.max(trace.maxGain,gain.value);}
       analyzer.getFloatTimeDomainData(samples);
       for(let i=0;i<samples.length;i++)trace.peak=Math.max(trace.peak,Math.abs(samples[i]));
       trace.state=node.context.state;
     },55);
   }
   const begin=AudioBufferSourceNode.prototype.start;
   AudioBufferSourceNode.prototype.start=function(...args){monitor(qa.buffers.get(this.buffer),this);return begin.apply(this,args)};
   const play=HTMLMediaElement.prototype.play;
   HTMLMediaElement.prototype.play=function(...args){
     const src=this.src||this.currentSrc;
     let n=src.startsWith('data:')?assets[atob(src.slice(src.indexOf(',')+1)).length]:src.split('/').pop().split('-')[0];
     monitor(n,qa.channel.get(this),this);
     return play.apply(this,args);
   }
 },assets);
 const details=()=>page.evaluate(()=>({bytes:qaForest.bytes,seen:qaForest.seen,tracks:qaForest.tracks}));
 try{
 const route=bots?'fleet&mode=river&bots='+bots:'logs';
 await page.goto('http://127.0.0.1:'+server.address().port+'/ushutrace/?view='+route+'&lang=ru&weather=sun');
 await page.waitForSelector('#launch',{state:'detached'});
 await page.waitForFunction(n=>qaForest.bytes.length>=n,6,{timeout:20000});
 await page.waitForTimeout(500);
 await page.mouse.click(315,23); // Autopilot in a 640 x 360 canvas
 const verify=async names=>{
   await page.waitForFunction(names=>names.every(n=>{const t=qaForest.tracks[n];return t?.state==='running'&&t.maxGain>.012&&t.peak>.0001;}),names,{timeout:+process.env.WAIT||180000});
   const result=await details();
   for(const n of names){
     const t=result.tracks[n];
     console.log('PASS',n,'gain',t.maxGain.toFixed(3),'source peak',t.peak.toFixed(3),'pan',t.pan?.toFixed(2),'plays',result.seen[n]);
   }
 };
 if(bots){
   await verify(['river','paddle','rival']);
   const tracks=(await details()).tracks;
   assert(tracks.rival.gain<=.341&&tracks.rival.gain<tracks.paddle.gain);
   assert(Math.abs(tracks.rival.pan)<=.861);
   await page.keyboard.press('p');
   await page.waitForFunction(()=>qaForest.tracks.river.paused);
   const count=(await details()).seen.rival;
   await page.waitForTimeout(650);
   assert.equal((await details()).seen.rival,count);
   assert.deepStrictEqual(errors,[]);
   console.log('PASS own and distant strokes, lower remote gain and pause');
   return;
 }
 await verify(['river','paddle','spring','raven']);
 await page.keyboard.press('c');
 await page.waitForFunction(()=>qaForest.tracks.spring?.paused);
 assert(!(await details()).tracks.river.paused);
 console.log('PASS weather fade');
 for(let i=0;i<3;i++)await page.keyboard.press('c');
 await page.waitForFunction(()=>!qaForest.tracks.spring.paused&&qaForest.tracks.spring.lastGain>.015);
 await verify(['beaver','woodpecker','squirrel']);
 await page.keyboard.press('p');
 await page.waitForFunction(()=>qaForest.tracks.river.paused&&qaForest.tracks.spring.paused);
 console.log('PASS pause');
 const result=await details();
 for(const n of ['raven','beaver','woodpecker','squirrel'])assert(result.seen[n]===1,'repeated '+n);
 assert(result.tracks.raven.pan<0&&result.tracks.beaver.pan>0,'incorrect banks');
 assert.deepStrictEqual(errors,[]);
 console.log('PASS solar chorus, river, paddle, four visible species, weather and pause');
 }catch(e){console.error(JSON.stringify(await details()));throw e;}
 }finally{await browser.close();server.close();}
})().catch(err=>{console.error(err);process.exit(1)});
