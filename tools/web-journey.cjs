// Usage: node tools/web-journey.cjs web/target/site
// Test the compiled GWT release in a loopback browser. Hold the game script
// for one click to exercise the album even with a warm cache.
const {chromium}=require('playwright'),path=require('path'),assert=require('assert'),fs=require('fs'),http=require('http');
const root=path.resolve(process.argv[2]||'web/target/site');
let depart;
const gate=new Promise(resolve=>{depart=resolve});
const server=http.createServer(async (req,res)=>{
 const u=new URL(req.url,'http://localhost').pathname.replace(/^\/ushutrace\//,'');const file=path.resolve(root,u||'index.html');
 if(!file.startsWith(root+path.sep)||!fs.existsSync(file)||!fs.statSync(file).isFile()){res.writeHead(404);res.end();return;}
 if(u==='ushu/ushu.nocache.js')await gate;
 res.setHeader('Content-Type',({'.css':'text/css','.webp':'image/webp','.mp3':'audio/mpeg','.js':'application/javascript','.html':'text/html','.svg':'image/svg+xml','.png':'image/png','.jpg':'image/jpeg','.txt':'text/plain; charset=utf-8'})[path.extname(file)]||'application/octet-stream');
 fs.createReadStream(file).pipe(res);
});
(async()=>{
 await new Promise(resolve=>server.listen(0,'127.0.0.1',resolve));
 const browser=await chromium.launch({headless:true,executablePath:process.env.CHROMIUM_PATH||undefined,args:['--disable-dev-shm-usage','--renderer-process-limit=2','--num-raster-threads=1','--disable-gpu-compositing','--ignore-gpu-blocklist','--enable-webgl','--enable-unsafe-swiftshader','--use-gl=angle','--use-angle=swiftshader']});
 try{
 const page=await browser.newPage({viewport:{width:640,height:360}});
 const url='http://127.0.0.1:'+server.address().port+'/ushutrace/';
 const issues=[], urls=[];
 page.on('request',r=>urls.push(new URL(r.url()).pathname));
 page.on('pageerror',e=>{issues.push(e.message);console.error(e.message)});
 page.on('response',r=>{if(r.status()>=400)issues.push(r.url())});
 page.setDefaultTimeout(115000);
 await page.addInitScript(()=>{
   window.routeProgress=[];
   document.addEventListener('DOMContentLoaded',()=>{
     const bar=document.querySelector('#stream');
     if(bar)new MutationObserver(()=>routeProgress.push(bar.value)).observe(bar,{attributes:true,attributeFilter:['value']});
   });
 });
 await page.goto(url+'?view=logs&lang=ru',{waitUntil:'domcontentloaded'});
 await page.waitForFunction(()=>[...document.querySelectorAll('.prints img')].every(el=>el.naturalWidth===480));
 const previews=['bus','bank','start'].map(k=>urls.findIndex(u=>u.endsWith('/'+k+'-small.webp')));
 assert(previews.every(i=>i>=0));
 assert(urls.every(u=>!u.match(/\/(bus|bank|start)\.webp$/)));
 console.log('First thumbnails',previews);
 await page.click('[data-full="bank"]');
 await page.waitForFunction(()=>!document.getElementById('full').hidden);
 assert.equal(await page.innerText('#caption'),'Сборка у моста');
 await page.keyboard.press('ArrowRight');
 await page.waitForFunction(()=>!document.getElementById('full').hidden && new URL(document.getElementById('full').src).pathname.endsWith('/start.webp'));
 assert(await page.evaluate(()=>new URL(document.querySelector('[data-full=start] img').src).search===new URL(document.getElementById('full').src).search));
 assert.equal(await page.innerText('#caption'),'Стапель');
 assert.equal(await page.locator('#full').evaluate(x=>x.naturalWidth),1536);
 await page.click('#zoom');
 assert(await page.locator('#picture').evaluate(el=>el.scrollWidth>el.clientWidth));
 await page.mouse.move(250,225);await page.mouse.down();await page.mouse.move(415,225,{steps:6});await page.mouse.up();
 await page.click('#zoom');
 await page.click('#next');
 await page.waitForFunction(()=>!document.getElementById('full').hidden && document.getElementById('full').src.endsWith('/bus.webp'));
 assert.equal(await page.innerText('#caption'),'Заброска');
 console.log('PASS full images, zoom, drag, navigation');
 depart();
 await page.waitForSelector('#enter',{state:'visible'});
 assert(Math.max(...previews)<urls.findIndex(u=>u.endsWith('/ushu.nocache.js')));
 const values=await page.evaluate(()=>window.routeProgress);
 console.log('Samples',values.length,'min',Math.min(...values),'max',Math.max(...values));
 assert(values.some(x=>x>0&&x<1));
 assert.equal(values[values.length-1],1);
 assert(values.every((x,i)=>i===0||x>=values[i-1]));
 assert(await page.locator('#photo').isVisible());
 assert.equal(await page.innerText('#caption'),'Заброска');
 await page.keyboard.press('Escape');
 await page.waitForSelector('#launch',{state:'detached'});
 await page.waitForSelector('canvas:visible',{state:'visible'});
 console.log('PASS gallery holds until Escape, reveal game');
 await page.goto(url+'?view=journey&lang=tt#start');
 await page.waitForSelector('#enter',{state:'visible'});
 assert.equal(await page.innerText('[data-full=bank]'),'Күпер янында');
 assert.equal(await page.innerText('#caption'),'Суга төшү');
 assert(await page.locator('#full').isVisible());
 await page.click('#close');
 await page.waitForSelector('#play',{state:'visible'});
 await page.click('#play');
 await page.waitForSelector('#launch',{state:'detached'});
 console.log('PASS album link');
 await page.goto(url+'?lang=en');
 await page.waitForSelector('#launch',{state:'detached'});
 await page.waitForSelector('canvas:visible',{state:'visible'});
 assert.deepStrictEqual(issues,[]);
 console.log('PASS ordinary start');
 }finally{await browser.close();server.close();}
})().catch(e=>{console.error(e);process.exit(1)});
