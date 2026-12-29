// Optional browser regression. Uses Playwright and an isolated page with all requests intercepted.
'use strict';
const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const {join}=require('node:path');
const root=join(__dirname,'src/main/site');
const cloud='https://ushutrace-349405259296.europe-west1.run.app/v1/';
const guest='guest', log='ushutrace.log.v1.';
const site='https://example.test/ushutrace/';
async function run(){
  const browser=await chromium.launch({executablePath:process.env.CHROMIUM || undefined});
  try{
    const tab=await browser.newPage({viewport:{width:375,height:640}});
    const issues=[], requests=[];
    tab.on('pageerror',e=>issues.push(e.message));
    tab.setDefaultTimeout(9000);
    const remote={revision:0,checkpoint:0,missions:[],records:{}};
    const second={...remote,history:[],devices:[]};
    const posts=[];
    let offline=false,conflict=true,hold,release,quota=0,unavailable=false;
    const route=async r=>{
      const req=r.request(), u=new URL(req.url());
      const js=opts=>r.fulfill({contentType:'text/javascript; charset=utf-8',headers:{'Access-Control-Allow-Origin':'*'},...opts});
      if(u.origin==='https://example.test'){
        if(u.pathname==='/ushutrace/')return r.fulfill({contentType:'text/html; charset=utf-8',body:'<link href="profile/diary.css" rel="stylesheet"><body><script src="lang.js"></script><script src="profile/diary.js"></script>'});
        const path=u.pathname.replace(/^\/ushutrace\//,'');
        if(['lang.js','profile/diary.js'].includes(path))return js({path:join(root,path)});
        if(path==='profile/diary.css')return r.fulfill({contentType:'text/css',path:join(root,path)});
      }
      requests.push(req.url());
      if(u.hostname==='www.gstatic.com'&&u.pathname.endsWith('/firebase-app.js'))
        return js({body:'export function initializeApp(){}'});
      if(u.hostname==='www.gstatic.com'&&u.pathname.endsWith('/firebase-auth.js'))
        return js({body:`
          const identity=uid=>uid?{uid,email:uid+'@example.test',getIdToken:async()=>uid}:null;
          const auth={authStateReady:async()=>{},currentUser:identity(sessionStorage.getItem('fakeUser'))};
          export function getAuth(){return auth;}
          export async function setPersistence(){}
          export async function signOut(){auth.currentUser=null;sessionStorage.removeItem('fakeUser');}
          export class GoogleAuthProvider {}
          export async function signInWithPopup(a,provider){
            if(!(provider instanceof GoogleAuthProvider))throw Error('unexpected provider');
            const code=window.popupError;
            if(code)throw Object.assign(Error('private-data@example.test'),{code,customData:{email:'private-user@example.test'}});
            sessionStorage.setItem('fakeUser','second');
            return {user:a.currentUser=identity('second')};
          }
          export async function signInWithEmailAndPassword(a,email){
            const uid=email.split('@')[0];
            sessionStorage.setItem('fakeUser',uid);
            return {user:a.currentUser=identity(uid)};
          }`});
      const send=(json,status=200)=>r.fulfill({json,status,headers:{'Access-Control-Allow-Origin':'*'}});
      if(req.url()===cloud+'config')return send({firebase:{projectId:'ushutrace',appId:'1:349405259296:web:test',authDomain:'ushutrace.firebaseapp.com',apiKey:'local'}});
      if(req.url()!==cloud+'progress') {issues.push(req.url());return r.abort();}
      if(offline)return r.abort();
      if(unavailable)return send({},503);
      if(quota&&req.method()==='POST')return r.fulfill({status:429,headers:{
        'Access-Control-Allow-Origin':'*','Access-Control-Expose-Headers':'Retry-After','Retry-After':String(quota)}});
      const id=req.headers().authorization;
      if(id==='Bearer second'){
        if(req.method()==='POST')Object.assign(second,req.postDataJSON(),{revision:second.revision+1});
        return send(second);
      }
      if(id!=='Bearer first')return send({},401);
      if(hold){const wait=hold;hold=null;await wait;}
      if(req.method()==='POST'){
        const data=req.postDataJSON();
        posts.push(data);
        if(!remote.history&&('history' in data||'devices' in data)){issues.push('legacy schema');return send({},400);}
        if(conflict){
          conflict=false;
          Object.assign(remote,{revision:1,checkpoint:1200,missions:['day1'],records:{bends:23000}});
          return send(remote,409);
        }
        if(data.revision!==remote.revision)return send(remote,409);
        Object.assign(remote,data,{revision:remote.revision+1});
      }
      return send(remote);
    };
    await tab.route('**/*',route);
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
      await tab.goto(site+'?lang='+lang);
      await tab.evaluate(()=>ushuProfile.show());
      assert.equal(await tab.locator('li').count(),9);
      assert(await tab.evaluate(()=>document.querySelector('dialog').scrollWidth<=document.querySelector('dialog').clientWidth));
    }
    // A pre-update guest has achievements but no timestamps. Keep them, with no made-up events.
    await tab.evaluate(k=>localStorage.setItem(k,JSON.stringify({
      revision:0,checkpoint:600,records:{bends:28000},missions:['bends']})),log+guest);
    await tab.reload();
    assert.equal(await checkpoint(),600);
    const cookie=async()=> (await tab.context().cookies(site)).find(c=>c.name==='ushuGuest1');
    assert.equal((await cookie()).path,'/ushutrace/');
    assert((await cookie()).secure);
    assert.equal((await cookie()).sameSite,'Lax');
    assert.equal((await tab.context().cookies('https://example.test/elsewhere/')).length,0);
    await tab.evaluate(()=>ushuProfile.show());
    assert.equal(await tab.locator('.timeline li').count(),0);
    await tab.evaluate(()=>ushuProfile.save(600,'bends','bends',26000));
    const guestCookie=(await cookie()).value;
    await tab.evaluate(k=>localStorage.removeItem(k),log+guest);
    await tab.reload();
    assert.equal(await checkpoint(),600);
    assert.equal(await tab.evaluate(()=>ushuProfile.best('bends')),26000);
    await tab.evaluate(()=>ushuProfile.show());
    assert.match(await tab.locator('.timeline li').textContent(),/Финиш.*Крутые излучины.*0:26/);
    assert.equal(await tab.locator('.timeline time[datetime]').count(),1);
    assert(await tab.locator('#devices').isHidden());
    // Reopen the guest session from its cookie, then write a repeat finish slower than the record.
    await tab.evaluate(()=>ushuProfile.save(0,'bends','bends',31000));
    assert.equal(await tab.locator('.timeline li').count(),2);
    const latestCookie=(await cookie()).value;
    assert.notEqual(latestCookie,guestCookie);
    assert.deepEqual(requests,[]);
    // Failed Google attempts must preserve guest data and keep account details out of the UI.
    await tab.click('#connect');
    const notice=tab.locator('.notice');
    const tryGoogle=async code=>{
      await tab.evaluate(v=>window.popupError=v,code);
      await tab.click('#google');
      const message=await notice.textContent();
      assert.doesNotMatch(message,/@example\.test/);
      assert.equal(await checkpoint(),600);
      assert.equal(await tab.evaluate(()=>ushuProfile.signedIn()),false);
      return message;
    };
    for(const [reason,expected] of [
      ['operation-not-allowed',/не настроен/],
      ['unauthorized-domain',/сайта.*не разрешён/],
      ['popup-blocked',/всплывающие окна/],
      ['network-request-failed',/подключение/],
      ['account-exists-with-different-credential',/паролем/],
      ['unknown-error',/недоступен/]
    ]){
      const code='auth/'+reason;
      const message=await tryGoogle(code);
      assert(message.includes(code),message);
      assert.match(message,expected);
      if(reason==='operation-not-allowed'){
        const translations=new Set();
        for(const lang of ['mhr','tt','en','ru']){
          await tab.evaluate(l=>{ushut.select(l);ushuProfile.show();},lang);
          const translated=await notice.textContent();
          assert(translated.includes(code));
          translations.add(translated);
        }
        assert.equal(translations.size,4);
        assert.equal(await notice.textContent(),message);
      }
    }
    const invalid=await tryGoogle('auth/private-code@example.test');
    assert.match(invalid,/недоступен/);
    assert.doesNotMatch(invalid,/auth\//);
    for(const reason of ['popup-closed-by-user','cancelled-popup-request','user-cancelled'])
      assert.equal(await tryGoogle('auth/'+reason),'');
    assert(!requests.includes(cloud+'progress'));
    await tab.evaluate(()=>delete window.popupError);
    await tab.click('#google');
    await status('Сохранено в облаке');
    assert.equal(await notice.textContent(),'');
    assert.equal(await checkpoint(),0);
    assert.equal(second.devices.length,1);
    assert.equal(second.history.length,0);
    assert.equal(await tab.locator('.timeline li').count(),0);
    await tab.click('#logout');
    assert.equal(await checkpoint(),600);
    await login('first');
    assert.equal(await checkpoint(),0);
    assert.match(await notice.textContent(),/До обновления сервера/);
    assert.equal(posts.length,0);
    await tab.click('#merge');await status('Сохранено в облаке');
    assert.equal(await checkpoint(),1200);
    assert.deepEqual(remote.missions,['bends','day1']);
    assert.equal(remote.records.bends,23000);
    assert.equal(remote.history,undefined);
    assert.equal(remote.devices,undefined);
    assert.equal(await tab.locator('.timeline li').count(),2);
    // The upgraded service may appear without a page reload. Upload pending events once.
    remote.history=[];remote.devices=[];
    await tab.evaluate(()=>ushuProfile.show());await status('Сохранено в облаке');
    assert.equal(await notice.textContent(),'');
    assert.equal(remote.history.length,2);
    assert.deepEqual(remote.history.map(e=>e.millis),[31000,26000]);
    assert.equal(remote.devices.length,1);
    const firstDevice=remote.devices[0];
    assert.notEqual(firstDevice.id,second.devices[0].id);
    assert.match(firstDevice.id,/^[a-f0-9]{32}$/);
    assert.deepEqual(Object.keys(firstDevice).sort(),['browser','first','id','last','platform']);
    assert.equal(firstDevice.first,firstDevice.last);
    assert(await tab.locator('#devices').isHidden());
    const writes=posts.length;
    await tab.reload();
    await tab.evaluate(()=>ushuProfile.show());await status('Сохранено в облаке');
    assert.equal(posts.length,writes);
    assert(await tab.locator('#merge').isHidden());
    // A separate browser profile connects to the same account, reads the cloud, and writes an event.
    const tablet=await browser.newPage({viewport:{width:320,height:640},userAgent:'Mozilla/5.0 (iPad) AppleWebKit/605.1 Safari/605.1'});
    tablet.on('pageerror',e=>issues.push(e.message));
    await tablet.route('**/*',route);
    await tablet.goto(site+'?lang=ru');
    await tablet.evaluate(()=>ushuProfile.show());
    await tablet.click('#connect');
    await tablet.fill('[name=email]','first@example.test');
    await tablet.fill('[name=password]','test-only');
    await tablet.click('#login');
    await tablet.waitForFunction(()=>document.querySelector('[role=status]').textContent.includes('Сохранено в облаке'));
    assert.equal(await tablet.locator('.timeline li').count(),2);
    assert.equal(remote.devices.length,2);
    assert.equal(remote.devices[0].platform,'ios');
    assert.equal(remote.devices[0].browser,'safari');
    assert.equal(await tablet.locator('#devices li').count(),2);
    await tablet.click('#devices summary');
    assert.match(await tablet.locator('#devices li').first().textContent(),/iOS · Safari · Это устройство.*Первый вход.*Последний вход/);
    assert(await tablet.evaluate(()=>document.querySelector('dialog').scrollWidth<=document.querySelector('dialog').clientWidth));
    await tablet.evaluate(()=>ushuProfile.save(0,'day1','',0));
    await tablet.waitForFunction(()=>document.querySelector('[role=status]').textContent.includes('Сохранено в облаке'));
    assert.equal(remote.history.length,3);
    await tablet.close();
    await tab.evaluate(()=>ushuProfile.show());await status('Сохранено в облаке');
    assert.equal(await tab.locator('#devices li').count(),2);
    assert.equal(await tab.locator('.timeline li').count(),3);
    assert.match(await tab.locator('.timeline li').first().textContent(),/Стоянка · День 1/);
    assert(await tab.locator('#merge').isHidden());
    assert.equal((await cookie()).value,latestCookie);
    await tab.click('#logout');
    await login('first');
    assert.equal(remote.devices.length,2);
    assert.equal(remote.devices[0].id,firstDevice.id);
    assert.equal(remote.devices[0].first,firstDevice.first);
    assert(remote.devices[0].last>firstDevice.last);
    assert.equal(remote.history.length,3);
    offline=true;
    await tab.evaluate(()=>ushuProfile.save(1800,'flood','flood',28000));
    await status('На устройстве');
    assert.equal(await checkpoint(),1800);
    offline=false;
    await tab.evaluate(()=>dispatchEvent(new Event('online')));
    await status('Сохранено в облаке');
    assert.equal(remote.checkpoint,1800);
    // A daily limit can last 25 hours when the clocks change. During the pause even a reload,
    // new checkpoints and reconnect events must not send requests. Resume with the latest data.
    await tab.clock.install();
    quota=90000;
    await tab.evaluate(()=>ushuProfile.save(2400,'day2','mid',38500));
    await status('Дневной лимит');
    assert(await tab.locator('#retry').isHidden());
    const afterLimit=requests.length;
    assert.equal(remote.checkpoint,1800);
    const deadlines=await tab.evaluate(k=>JSON.parse(localStorage.getItem(k)).until-Date.now(),log+'backoff');
    assert(deadlines>89990000&&deadlines<=90000000);
    for(const [lang,label] of [['mhr','Кечылан'],['tt','Көнлек'],['en','Daily limit'],['ru','Дневной лимит']]){
      await tab.goto(site+'?lang='+lang);
      await tab.evaluate(()=>{ushuProfile.show();dispatchEvent(new Event('online'));});
      await status(label);
      assert.equal(await checkpoint(),2400);
    }
    await tab.evaluate(()=>ushuProfile.save(3000,'day3','end',45000));
    await tab.clock.fastForward(89000000);
    assert.equal(requests.length,afterLimit);
    quota=0;
    await tab.clock.fastForward(1100000);
    await status('Сохранено в облаке');
    assert.equal(remote.checkpoint,3000);
    assert.equal(remote.records.mid,38500);
    assert.equal(remote.records.end,45000);
    assert.equal(await tab.evaluate(k=>localStorage.getItem(k),log+'backoff'),null);
    // No indefinite polling against a disabled service. The retry button remains available.
    unavailable=true;
    await tab.evaluate(()=>ushuProfile.save(3600,'mill','mill',12500));
    await status('На устройстве');
    const afterUnavailable=requests.length;
    await tab.evaluate(()=>{ushuProfile.save(4200,'','',0);ushuProfile.show();});
    await tab.reload();
    await tab.evaluate(()=>ushuProfile.show());
    await status('На устройстве');
    assert.equal(requests.length,afterUnavailable);
    for(const [step,delay] of [[2,31000],[3,121000]]){
      await tab.clock.fastForward(delay);
      await tab.waitForFunction(({k,step})=>JSON.parse(localStorage.getItem(k))?.failures===step,
        {k:log+'backoff',step});
    }
    await status('Нажмите «Повторить»');
    const exhausted=requests.length;
    await tab.clock.fastForward(7200000);
    assert.equal(requests.length,exhausted);
    unavailable=false;
    await tab.click('#retry');
    await status('Сохранено в облаке');
    assert.equal(remote.checkpoint,4200);
    assert.equal(remote.records.mill,12500);
    assert.equal(remote.history.length,8);
    assert.equal(new Set(remote.history.map(e=>e.id)).size,8);
    assert.match(await tab.locator('.timeline').textContent(),/Веха 7/);
    hold=new Promise(go=>{release=go;});
    const waiting=tab.waitForRequest(cloud+'progress');
    await tab.evaluate(()=>ushuProfile.save(4800,'','',0));
    await waiting;
    await tab.click('#logout');
    assert.equal(await checkpoint(),600);
    await login('second');
    release();
    await tab.waitForLoadState('networkidle');
    assert.equal(await checkpoint(),0);
    assert.equal(await tab.evaluate(()=>ushuProfile.best('bends')),0);
    assert.equal((await cookie()).value,latestCookie);
    assert(await tab.locator('#devices').isHidden());
    assert.equal(await tab.locator('.timeline li').count(),0);
    assert.equal(await tab.evaluate(k=>JSON.parse(localStorage.getItem(k)).checkpoint,log+guest),600);
    // A manual retry on a freshly reloaded tab must restore the signed-in user right away,
    // rather than just loading the Firebase config and idling until the previous deadline.
    unavailable=true;
    await tab.evaluate(()=>ushuProfile.show());
    await status('На устройстве');
    await tab.reload();
    await tab.evaluate(()=>ushuProfile.show());
    await status('На устройстве');
    unavailable=false;
    await tab.click('#retry');
    await status('Сохранено в облаке');
    assert.equal(await checkpoint(),0);
    await tab.click('#logout');
    await tab.click('#diary-close');
    const network=requests.length;
    await tab.evaluate(()=>{for(let i=0;i<105;i++)ushuProfile.save(0,'bends','bends',32000+i);});
    await tab.evaluate(()=>ushuProfile.show());
    assert.equal(await tab.locator('.timeline li').count(),100);
    assert((await cookie()).value.length<3000);
    await tab.evaluate(()=>localStorage.clear());
    await tab.reload();
    await tab.evaluate(()=>ushuProfile.show());
    assert.equal(await tab.locator('.timeline li').count(),8);
    assert.equal(await checkpoint(),600);
    assert.equal(await tab.evaluate(()=>ushuProfile.best('bends')),26000);
    assert.equal(requests.length,network);
    assert.deepEqual(issues,[]);
    console.log('PASS: four locales, cookie recovery, guest import, history retention, old/new APIs, two devices, Google errors and retry, two accounts, conflict, offline, 429 across reload, 503 backoff, retry, late account response');
  }finally{await browser.close();}
}
run().catch(e=>{console.error(e);process.exitCode=1;});
