// Optional browser regression. Uses Playwright and an isolated page with all requests intercepted.
'use strict';
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {join}=require('node:path');
const root=join(__dirname,'src/main/site');
const cloud='https://ushutrace-349405259296.europe-west1.run.app/v1/';
const guest='guest', log='ushutrace.log.v1.';
async function run(){
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM || undefined});
  try{
    const tab=await browser.newPage({viewport:{width:375,height:640}});
    const issues=[], requests=[];
    tab.on('pageerror',e=>issues.push(e.message));
    tab.setDefaultTimeout(9000);
    const remote={revision:0,checkpoint:0,missions:[],records:{}};
    let offline=false,conflict=true,hold,release;
    await tab.route('**/*',async r=>{
      const req=r.request(), u=new URL(req.url());
      const js=opts=>r.fulfill({contentType:'text/javascript; charset=utf-8',headers:{'Access-Control-Allow-Origin':'*'},...opts});
      if(u.origin==='https://example.test'){
        if(u.pathname==='/')return r.fulfill({contentType:'text/html; charset=utf-8',body:'<body><script src="lang.js"></script><script src="profile/diary.js"></script>'});
        if(['/lang.js','/profile/diary.js'].includes(u.pathname))return js({path:join(root,u.pathname)});
      }
      requests.push(req.url());
      if(u.hostname==='www.gstatic.com'&&u.pathname.endsWith('/firebase-app.js'))
        return js({body:'export function initializeApp(){}'});
      if(u.hostname==='www.gstatic.com'&&u.pathname.endsWith('/firebase-auth.js'))
        return js({body:`
          const auth={authStateReady:async()=>{},currentUser:null};
          export function getAuth(){return auth;}
          export async function setPersistence(){}
          export async function signOut(){auth.currentUser=null;}
          export async function signInWithEmailAndPassword(a,email){
            const uid=email.split('@')[0];
            return {user:a.currentUser={email,uid,getIdToken:async()=>uid}};
          }`});
      const send=(json,status=200)=>r.fulfill({json,status,headers:{'Access-Control-Allow-Origin':'*'}});
      if(req.url()===cloud+'config')return send({firebase:{projectId:'ushutrace',appId:'1:349405259296:web:test',authDomain:'ushutrace.firebaseapp.com',apiKey:'local'}});
      if(req.url()!==cloud+'progress') {issues.push(req.url());return r.abort();}
      if(offline)return r.abort();
      const id=req.headers().authorization;
      if(id==='Bearer second')return send({revision:0,checkpoint:0,missions:[],records:{}});
      if(id!=='Bearer first')return send({},401);
      if(hold){const wait=hold;hold=null;await wait;}
      if(req.method()==='POST'){
        const data=req.postDataJSON();
        if(conflict){
          conflict=false;
          Object.assign(remote,{revision:1,checkpoint:1200,missions:['day1'],records:{bends:23000}});
          return send(remote,409);
        }
        if(data.revision!==remote.revision)return send(remote,409);
        Object.assign(remote,data,{revision:remote.revision+1});
      }
      return send(remote);
    });
    const status=s=>tab.waitForFunction(v=>document.querySelector('[role=status]').textContent.includes(v),s);
    const checkpoint=()=>tab.evaluate(()=>ushuProfile.checkpoint());
    const login=async user=>{
      await tab.click('#connect');
      await tab.fill('[name=email]',user+'@example.test');
      await tab.fill('[name=password]','test-only');
      await tab.click('#login');
      await status('Сохранено в облаке');
    };
    for(const lang of ['mhr','tt','en','ru']){
      await tab.goto('https://example.test/?lang='+lang);
      await tab.evaluate(()=>ushuProfile.show());
      assert.equal(await tab.locator('li').count(),9);
      assert(await tab.evaluate(()=>document.querySelector('dialog').scrollWidth<=document.querySelector('dialog').clientWidth));
    }
    await tab.evaluate(()=>ushuProfile.save(600,'bends','bends',26000));
    await tab.reload();
    assert.equal(await checkpoint(),600);
    assert.deepEqual(requests,[]);
    await tab.evaluate(()=>ushuProfile.show());
    await login('first');
    assert.equal(await checkpoint(),0);
    await tab.click('#merge');await status('Сохранено в облаке');
    assert.equal(await checkpoint(),1200);
    assert.deepEqual(remote.missions,['bends','day1']);
    assert.equal(remote.records.bends,23000);
    offline=true;
    await tab.evaluate(()=>ushuProfile.save(1800,'flood','flood',28000));
    await status('На устройстве');
    assert.equal(await checkpoint(),1800);
    offline=false;
    await tab.evaluate(()=>dispatchEvent(new Event('online')));
    await status('Сохранено в облаке');
    assert.equal(remote.checkpoint,1800);
    hold=new Promise(go=>{release=go;});
    const waiting=tab.waitForRequest(cloud+'progress');
    await tab.evaluate(()=>ushuProfile.save(2400,'','',0));
    await waiting;
    await tab.click('#logout');
    assert.equal(await checkpoint(),600);
    await login('second');
    release();
    await tab.waitForLoadState('networkidle');
    assert.equal(await checkpoint(),0);
    assert.equal(await tab.evaluate(()=>ushuProfile.best('bends')),0);
    assert.equal(await tab.evaluate(k=>JSON.parse(localStorage.getItem(k)).checkpoint,log+guest),600);
    assert.deepEqual(issues,[]);
    console.log('PASS: four locales, guest, two accounts, conflict, offline, late account response');
  }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;});
