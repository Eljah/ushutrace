const {chromium}=require('playwright'),assert=require('assert/strict');
const dir=process.argv[2],width=1600,height=900;
const delta=(n,base)=>((n-base+540)%360)-180;
(async()=>{
const browser=await chromium.launch({executablePath:process.env.CHROMIUM_PATH,headless:true,args:['--disable-dev-shm-usage','--enable-unsafe-swiftshader','--ignore-gpu-blocklist','--use-angle=swiftshader']});
try{
const p=await browser.newPage({viewport:{width,height}});
let errors=[],js;
p.on('pageerror',e=>errors.push(e.message));p.on('response',r=>{ if(r.status()>399)errors.push('HTTP '+r.status()+' '+r.url()); if(/.cache.js$/.test(r.url()))js=r.url() });
await p.addInitScript(()=>{
 // Deterministic GWT frame clock. Continue rendering after freezing the paddlers,
 // and measure yaw from the actual hull draw, independent of the on-screen label.
 if (window !== window.top) { window.Date=window.top.Date; return; }
 let stamp=1700000000000;
 const RealDate=Date;
 window.Date=class extends RealDate{constructor(...args){super(...(args.length?args:[stamp]));}static now(){return stamp;}};
 window.advance=ms=>stamp+=ms;
 window.orbitQA={frames:0,angle:null};
 const QA=window.orbitQA;
 const rn=new WeakMap(),web=WebGLRenderingContext.prototype;
 const gu=web.getUniformLocation,uf=web.uniform4f,ut=web.uniform1f;
 web.getUniformLocation=function(prog,name){let l=gu.apply(this,arguments);if(l)rn.set(l,name);return l;};
 let basis=null,scale=null;
 web.uniform4f=function(l,a,b,c,d){if(rn.get(l)==='basis')basis=[a,b,c,d];if(rn.get(l)==='scale')scale=[a,b,c,d];return uf.apply(this,arguments)};
 web.uniform1f=function(l,t){
   if(rn.get(l)==='transition'&&basis&&scale&&Math.abs(Math.abs(scale[0])-.036)<.00001){
       const angle=Math.atan2(basis[1],basis[0])*180/Math.PI;
       QA.angle=(angle+t*3.75+360)%360;QA.frames++;
   }
   return ut.apply(this,arguments);
 };
});
const tick=async(ms=0)=>{let before=await p.evaluate(dt=>{advance(dt);return orbitQA.frames},ms); await p.waitForFunction(n=>orbitQA.frames>n,before,{timeout:6000});};
const status=async()=>await p.evaluate(()=>orbitQA);
await p.goto("http://127.0.0.1:"+process.env.PORT+"/?view=boat&mode=game");
await p.waitForFunction(()=>window.orbitQA.frames>2,undefined,{timeout:16000});
console.log("build",js,"initial",await status());
const glInfo=await p.evaluate(()=>{let c=Array.from(document.querySelectorAll("canvas")).map(el=>el.getContext("webgl")).find(v=>v); return {bits:c.getParameter(c.DEPTH_BITS),error:c.getError()};});
console.log("webgl",glInfo); assert(glInfo.bits>=16); assert.equal(glInfo.error,0);
assert((await Promise.all(p.frames().map(frame=>frame.evaluate(()=>window.Date===window.top.Date)))).every(Boolean),"GWT iframe clock differs from parent");
await p.mouse.click(680,400); // stop autorotation
if(process.env.REVERSE)await p.mouse.click(865,829);
let elapsed=+(process.env.PHASE||626);
while(elapsed>0){let dt=Math.min(40,elapsed);await tick(dt);elapsed-=dt;}
await p.keyboard.press('Space');await tick();
const clocks=await Promise.all(p.frames().map(frame=>frame.evaluate(()=>Date.now()-1700000000000))); console.log("elapsed",clocks[0],"ms, reverse",!!process.env.REVERSE); assert(clocks.every(t=>t===+(process.env.PHASE||626)),"GWT clocks diverged");
const shots=[],save=async(degrees,name)=>{
  const before=await status();
  const dx=Math.round(delta(degrees,before.angle)*width/360);
  const x0=width/2-dx/2;
  await p.mouse.move(x0,410);await p.mouse.down();await p.mouse.move(x0+dx,410,{steps:3});await p.mouse.up();
  await tick(50);await tick();
  const after=await status();
  console.log('target',degrees,'angle',after.angle.toFixed(3));
  assert(Math.abs(delta(after.angle,degrees))<.35,'angle mismatch');
  const frame=await p.screenshot({path:dir+'/'+name+'.png'});
  shots.push({degrees,angle:after.angle,frame});
};
for(const a of [90,270,135,225])await save(a,'view-'+a);
await save(90,'check-90');
assert.equal(errors.length,0,errors.join('; '));
assert(shots[0].frame.equals(shots[4].frame),'The same paused view changed when returning to the first angle');
console.log("OK. All angles match, and the 90-degree frame is pixel-identical after returning to the first angle.");
}finally{await browser.close();}
})().catch(e=>{console.error(e);process.exitCode=1});
