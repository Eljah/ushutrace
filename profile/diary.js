'use strict';
// Game events go to a local log first. Only an explicit sign-in connects a log to a UID.
(() => {
  const base='https://ushutrace-349405259296.europe-west1.run.app/v1/';
  const prefix='ushutrace.log.v1.', session=prefix+'session', guest='guest';
  const missions=['day1','day2','day3','mill','journey','bends','flood','practice','local'];
  const safeKey = k => /^[a-zA-Z0-9][a-zA-Z0-9._:-]{0,79}$/.test(k)&&!['constructor','prototype'].includes(k);
  const validId=id=>typeof id==='string'&&/^[0-9a-f]{32}$/.test(id);
  const validDate=at=>Number.isSafeInteger(at)&&at>0&&at<=4102444800000;
  const validMarker=m=>Number.isInteger(m)&&m>=0&&m%600===0&&m<=50400;
  const randomId=()=>Array.from(crypto.getRandomValues(new Uint8Array(16)),b=>b.toString(16).padStart(2,'0')).join('');
  const platforms={android:'Android',ios:'iOS',windows:'Windows',mac:'macOS',linux:'Linux',other:'Другая ОС'};
  const browsers={chrome:'Chrome',firefox:'Firefox',safari:'Safari',edge:'Edge',opera:'Opera',other:'Другой браузер'};
  // Same ordering and retention as Progress.merge on the server. One event ID survives retries,
  // offline edits, explicit guest imports and transaction conflicts.
  const newest=field=>(a,b)=>b[field]-a[field]||(a.id<b.id?-1:a.id>b.id?1:0);
  function merge(a={},b={}) {
    const r={revision:0,checkpoint:0,missions:[],records:Object.create(null)};
    const events=new Map(), devices=new Map();
    for (const item of [a,b]) {
      if(!item)continue;
      if(Number.isSafeInteger(item.revision))r.revision=Math.max(item.revision,r.revision);
      const m=item.checkpoint;
      if(validMarker(m))r.checkpoint=Math.max(r.checkpoint,m);
      if(Array.isArray(item.missions))for(const id of item.missions)
        if(missions.includes(id)&&!r.missions.includes(id))r.missions.push(id);
      for(const [k,ms] of Object.entries(item.records||{}))
        if(safeKey(k)&&Number.isInteger(ms)&&ms>0&&ms<=2147483647)
          r.records[k]=Math.min(r.records[k]||ms,ms);
      if(Array.isArray(item.history))for(const row of item.history){
        const {id,at,checkpoint,mission,millis}=row||{};
        if(validId(id)&&!events.has(id)&&validDate(at)&&validMarker(checkpoint)
          &&Number.isInteger(millis)&&millis>=0&&millis<=2147483647
          &&(missions.includes(mission)||(mission===''&&checkpoint>0&&millis===0)))
          events.set(id,{id,at,checkpoint,mission,millis});
      }
      if(Array.isArray(item.devices))for(const row of item.devices){
        const {id,platform,browser,first,last}=row||{};
        if(!validId(id)||!validDate(first)||!validDate(last)||first>last||
          typeof platform!=='string'||typeof browser!=='string'||
          !Object.hasOwn(platforms,platform)||!Object.hasOwn(browsers,browser))continue;
        const old=devices.get(id);
        const info=old&&old.last>=last?old:{id,platform,browser,last};
        devices.set(id,{...info,first:old?Math.min(old.first,first):first});
      }
    }
    r.missions.sort();
    r.history=[...events.values()].sort(newest('at')).slice(0,100);
    r.devices=[...devices.values()].sort(newest('last')).slice(0,12);
    return r;
  }
  function covers(remote,local,withHistory=true) {
    return remote.checkpoint>=local.checkpoint && local.missions.every(m=>remote.missions.includes(m))
      && Object.entries(local.records).every(([k,v])=>remote.records[k]&&remote.records[k]<=v)
      && (!withHistory||(local.history.every((e,i)=>remote.history[i]?.id===e.id)
        &&local.devices.every(d=>remote.devices.some(r=>r.id===d.id&&r.first<=d.first&&r.last>=d.last))));
  }
  // Only a small guest snapshot travels with static requests. Never include credentials, account
  // history or device identifiers. Arrays keep the cookie bounded even for long record keys.
  const cookieName='ushuGuest1=';
  const cookiePath=location.pathname.startsWith('/ushutrace/')?'/ushutrace/':'/';
  function guestCookie(){
    try{
      const text=document.cookie.split('; ').find(s=>s.startsWith(cookieName));
      if(!text||text.length>3000)return;
      const [checkpoint,done,records,rows]=JSON.parse(atob(text.slice(cookieName.length)));
      return {checkpoint,missions:done,records:Object.fromEntries(records.slice(0,8)),
        history:rows.slice(0,8).map(([id,at,checkpoint,mission,millis])=>({id,at,checkpoint,mission,millis}))};
    }catch(_){}
  }
  function writeGuest(value){
    try{
      const text=btoa(JSON.stringify([value.checkpoint,value.missions,Object.entries(value.records).slice(-8),
        value.history.slice(0,8).map(e=>[e.id,e.at,e.checkpoint,e.mission,e.millis])]));
      document.cookie=cookieName+text+'; Path='+cookiePath+'; Max-Age=31536000; SameSite=Lax; Secure';
      return document.cookie.split('; ').includes(cookieName+text);
    }catch(_){return false;}
  }
  const memory=new Map();
  const storageIssues=new Map();
  function read(key) {
    let stored;
    try{stored=JSON.parse(localStorage.getItem(prefix+key));}catch(_){}
    const value=merge(memory.get(key),stored);
    if(key===guest){
      const copy=merge(value,guestCookie());
      copy.devices=[];
      return copy;
    }
    return value;
  }
  function put(key,value){
    memory.set(key,value);
    const cookie=key===guest&&writeGuest(value);
    try{
      localStorage.setItem(prefix+key,JSON.stringify(value));
      storageIssues.delete(key);
    }catch(_){
      storageIssues.set(key,cookie?'В cookie сохраняются только последние 8 событий.':
        'Без локального хранилища прогресс пропадёт при закрытии.');
    }
  }
  function remembered() {try{return sessionStorage.getItem(session);}catch(_){return null;}}
  function remember(key){try{key?sessionStorage.setItem(session,key):sessionStorage.removeItem(session);}catch(_){}}
  let key=remembered()||guest, state=read(key);
  if(key===guest&&(state.checkpoint||state.missions.length||state.history.length)&&!guestCookie())writeGuest(state);
  let current=null, auth, sdk, loading, serial=0, running=false, timer=0;
  let deviceId, historyApi;
  function registerDevice(explicit){
    // A browser profile per account, not a hardware fingerprint. Collect only broad OS/browser
    // categories. Reloading the page should not consume a write or change the last sign-in.
    const storageKey=prefix+'device.'+key;
    try{deviceId=localStorage.getItem(storageKey);}catch(_){}
    if(!validId(deviceId))try{deviceId=sessionStorage.getItem(storageKey);}catch(_){}
    if(!validId(deviceId)){
      deviceId=randomId();
      try{localStorage.setItem(storageKey,deviceId);}catch(_){}
      try{sessionStorage.setItem(storageKey,deviceId);}catch(_){}
    }
    if(!explicit&&state.devices.some(d=>d.id===deviceId))return;
    const ua=navigator.userAgent;
    const platform=/Android/.test(ua)?'android':/iPhone|iPad|iPod/.test(ua)?'ios':
      /Windows/.test(ua)?'windows':/Macintosh/.test(ua)?'mac':/Linux/.test(ua)?'linux':'other';
    const browser=/Edg(A|iOS)?\//.test(ua)?'edge':/OPR\//.test(ua)?'opera':/Firefox|FxiOS/.test(ua)?'firefox':
      /Chrome|CriOS/.test(ua)?'chrome':/Safari/.test(ua)?'safari':'other';
    const now=Date.now();
    state=merge(state,{devices:[{id:deviceId,platform,browser,first:now,last:now}]});
    put(key,state);
  }
  let status=key===guest?'local':'offline', prompted=false, note='', busy=false;
  const signed=()=>key!==guest;
  // The server quota is shared. Persist only the deadline and failure count, never credentials.
  const retryKey=prefix+'backoff', delays=[30000,120000,1800000], maxQuota=25*3600000;
  function readPause(){
    try{
      const p=JSON.parse(localStorage.getItem(retryKey));
      if(p&&Number.isSafeInteger(p.until)&&p.until>Date.now()&&p.until<=Date.now()+maxQuota&&
          Number.isInteger(p.failures)&&p.failures>=0&&p.failures<=delays.length)return p;
    }catch(_){}
    return null;
  }
  let pause=readPause();
  function setPause(p){
    pause=p;
    try{p?localStorage.setItem(retryKey,JSON.stringify(p)):localStorage.removeItem(retryKey);}catch(_){}
  }
  function defer(userAction=false){
    if(!pause||pause.until<=Date.now()||(userAction&&pause.failures))return false;
    clearTimeout(timer);
    status=pause.failures?'offline':'quota';
    // After two failed automatic retries, wait for a new game event or explicit retry.
    if(pause.failures<delays.length)timer=setTimeout(resume,pause.until-Date.now()+50);
    paint();
    return true;
  }
  function failed(error){
    const failures=Math.min((pause?.failures||0)+1,delays.length);
    if(error?.quotaMs)setPause({until:Date.now()+error.quotaMs,failures:0});
    else if(pause?.failures!==0||pause.until<=Date.now())
      setPause({until:Date.now()+delays[failures-1],failures});
    defer();
  }
  function resume(userAction=false){
    if((!signed()&&!prompted)||running||defer(userAction))return;
    clearTimeout(timer);
    if(current)sync(userAction);
    else if(auth&&!signed()){status='local';paint();}
    else connect(userAction);
  }
  function save(metres,mission,name,ms) {
    const delta={checkpoint:metres,missions:[mission],records:ms>0?{[name]:ms}:{},
      history:[{id:randomId(),at:Date.now(),checkpoint:metres,mission,millis:ms}]};
    state=merge(merge(state,read(key)),delta);
    put(key,state);
    if(signed())resume();
    paint();
  }
  async function request(path,options={}) {
    const controller=new AbortController(), cancel=setTimeout(()=>controller.abort(),25000);
    try {
      const res=await fetch(base+path,{...options,cache:'no-store',credentials:'omit',redirect:'error',
        referrerPolicy:'no-referrer',signal:controller.signal});
      if(res.status===429){
        // Retry-After is in seconds to the server's next quota day, including DST changes.
        const seconds=Number(res.headers.get('Retry-After'));
        const wait=Number.isSafeInteger(seconds)&&seconds>0?seconds*1000:3600000;
        throw Object.assign(Error('quota'),{quotaMs:Math.min(wait,maxQuota)});
      }
      if(!res.ok&&!(path==='progress'&&res.status===409))throw Error('unavailable');
      return {json:await res.json(),conflict:res.status===409};
    } finally {clearTimeout(cancel);}
  }
  // A response to a previous account or a previous session never reaches the active log.
  async function sync(userAction=false){
    if(!current||running||!signed())return;
    const seq=serial, user=current;
    clearTimeout(timer);
    running=true;status='busy';paint();
    try{
      for(let attempt=0;attempt<5;attempt++){
        const token=await user.getIdToken();
        if(seq!==serial||defer(userAction))return;
        const headers={Authorization:'Bearer '+token};
        // Legacy Cloud Run revisions reject additional fields. Keep events queued locally
        // until the first response that advertises support, without breaking progress sync.
        const {revision,checkpoint,missions,records}=state;
        const opts=attempt===0?{headers}:{method:'POST',headers:{...headers,'Content-Type':'application/json'},
          body:JSON.stringify(historyApi?state:{revision,checkpoint,missions,records})};
        const {json,conflict}=await request('progress',opts);
        if(seq!==serial)return;
        if(!Number.isSafeInteger(json.revision)||!Array.isArray(json.missions)||!json.records)throw Error('progress');
        historyApi=Array.isArray(json.history)&&Array.isArray(json.devices);
        const remote=merge(json);
        state=merge(remote,merge(state,read(key)));
        state.revision=remote.revision;
        put(key,state);
        if(covers(remote,state,historyApi)){
          if(pause?.failures||pause?.until<=Date.now())setPause(null);
          status='synced';return;
        }
        if(conflict)continue;
      }
      throw Error('retry');
    }catch(error){
      if(seq===serial)failed(error);
    }finally{if(seq===serial){running=false;paint();}}
  }
  function change(user,userAction=false,explicit=false){
    serial++;clearTimeout(timer);running=false;
    current=user;
    remember(user?'u:'+user.uid:null);
    key=user?'u:'+user.uid:guest;
    state=read(key);
    deviceId=historyApi=undefined;
    if(user)registerDevice(explicit);
    status=user?'busy':'local';note='';busy=false;
    if(user)resume(userAction);
    paint();
  }
  function connect(userAction=false){
    if(loading)return loading;
    const previous=key, started=serial;
    loading=(async()=>{
      status='busy';paint();
      const config=(await request('config')).json.firebase;
      if(config.projectId!=='ushutrace'||config.authDomain!=='ushutrace.firebaseapp.com'||
        !config.appId.startsWith('1:349405259296:web:')||!config.apiKey)throw Error('invalid config');
      const [app,authModule]=await Promise.all([
        import('https://www.gstatic.com/firebasejs/13.5.1/firebase-app.js'),
        import('https://www.gstatic.com/firebasejs/13.5.1/firebase-auth.js')
      ]);
      sdk=authModule;
      const instance=sdk.getAuth(app.initializeApp(config,'ushutrace'));
      await sdk.setPersistence(instance,sdk.browserSessionPersistence);
      await instance.authStateReady();
      // A logout can happen offline before the SDK has finished loading.
      // Never restore a cached Firebase user when the player chose Guest.
      if(instance.currentUser&&(started!==serial||previous!=='u:'+instance.currentUser.uid))
        await sdk.signOut(instance);
      auth=instance;
      if(started===serial){
        if(!auth.currentUser&&pause?.failures)setPause(null);
        change(auth.currentUser,userAction);
      }else paint();
    })().catch(error=>{
      loading=null;
      if(started===serial||prompted)failed(error);
      paint();
    });
    return loading;
  }
  window.addEventListener('online',()=>resume(true));
  window.addEventListener('storage',e=>{
    if(e.key===retryKey){
      pause=readPause();
      if(pause&&!running&&(signed()||prompted))defer();
    }
    if(e.key===prefix+key){state=merge(state,read(key));paint();}
  });

  // The page can be played as a guest without loading any Google scripts.
  const i18n=window.ushut, t=i18n.t;
  i18n.add(`
Дневник сплава|River log|Сплав көндәлеге|Поход дневник
Гость|Guest|Кунак|Уна
Вехи|Markers|Билгеләр|Пале-влак
Пройдено|Completed|Үтелде|Эртымӧ
День 1|Day 1|1 нче көн|1-ше кече
День 2|Day 2|2 нче көн|2-шо кече
День 3|Day 3|3 нче көн|3-шо кече
Три дня до Мельницы|Three days to the Mill|Тәгәрмәнгә өч көн|Вакш деке кум кече
До моста А-295|To A-295 bridge|А-295 күперенә|А-295 кӱвар марте
Крутые излучины|Tight bends|Кискен борылышлар|Эҥер мугыр-влак
После половодья|After the flood|Ташудан соң|Вӱд волымо деч вара
Порог Мельница|Mill rapid|Тәгәрмән шарлавыгы|Вакш кӱ лондем
Три дня здесь|Three days here|Монда өч көн|Тыште кум кече
Метки через каждые 600 м. Вернуться к вехе можно из главного меню.|Markers every 600 m. Resume from the main menu.|Һәр 600 м саен билге. Төп менюдан дәвам итеп була.|Кажне 600 м гыч пале. Тӱҥ меню гыч умбакыже каяш лиеш.
Сохранено в этом браузере|Saved in this browser|Бу браузерда сакланды|Тиде браузерыште аралыме
Без локального хранилища прогресс пропадёт при закрытии.|Storage unavailable. Local progress will be lost when you close the page.|Саклагыч юк. Ябылганда мәгълүмат югалачак.|Аралаш вер уке. Тӱкылалтме годым данный йомеш.
В cookie сохраняются только последние 8 событий.|Only the last 8 events fit in the cookie.|Cookie файлында соңгы 8 вакыйга гына саклана.|Cookie файлеш пытартыш 8 лиймаш гына аралалтеш.
История сплава|Trip history|Сплав тарихы|Поход историй
Здесь появятся вехи, стоянки и финиши.|Markers, camps and finishes will appear here.|Монда билгеләр, тукталышлар һәм финишлар күренәчәк.|Тушто пале-влак, шогымо вер-влак да финиш-влак лийыт.
Веха|Marker|Билге|Пале
Стоянка|Camp|Тукталыш|Шогымо вер
Финиш|Finish|Финиш|Финиш
Все записи|All entries|Барлык язмалар|Чыла возымаш
Устройства|Devices|Җайланмалар|Устройствыла
Каждый профиль браузера считается отдельным устройством.|Each browser profile counts as a separate device.|Һәр браузер профиле аерым җайланма дип санала.|Браузерын кажне профильже посна устройство семын шотлалтеш.
Первый вход|First sign-in|Беренче керү|Икымше пурымо
Последний вход|Last sign-in|Соңгы керү|Пытартыш пурымо
Это устройство|This device|Бу җайланма|Тиде устройство
Другой браузер|Other browser|Башка браузер|Вес браузер
Другая ОС|Other OS|Башка система|Вес системе
До обновления сервера история сплава и устройств хранится только в этом браузере.|Trip and device history stays in this browser until the server is updated.|Сервер яңартылганчы сплав һәм җайланмалар тарихы шушы браузерда гына саклана.|Серверым уэмдымешке поход да устройство-влак историй тиде браузерыште гына аралалтеш.
Сохранено в облаке|Synced to the cloud|Болытта сакланды|Пылыште аралыме
Синхронизация…|Syncing…|Синхронлаштыру…|Синхронизаций…
Сервер пока недоступен. Можно играть без входа.|Server unavailable. You can play as a guest.|Серверга тоташып булмый. Кунак булып уйнап була.|Сервер уке. Уна гай модаш лиеш.
На устройстве. Повторим отправку при подключении.|Saved locally. Will retry when connected.|Җайланмада сакланды. Тоташкач кабат җибәрербез.|Устройствыште аралыме. Ушнымек угыч колтена.
На устройстве. Нажмите «Повторить» для синхронизации.|Saved locally. Choose Retry to sync.|Җайланмада сакланды. Синхронлаштыру өчен «Кабатлау» төймәсенә басыгыз.|Устройствыште аралыме. Синхронизацийлан «Угыч» полдышым темдалза.
Дневной лимит исчерпан. Прогресс на устройстве. Синхронизация после|Daily limit reached. Progress stays on this device. Sync resumes after|Көнлек чиккә җиттек. Нәтиҗәләр җайланмада саклана. Синхронлаштыру вакыты|Кечылан лимит пытыш. Результат устройствыште аралалтеш. Синхронизаций жап
Войти для синхронизации|Sign in to sync|Синхронлаштыру өчен керү|Синхронизацийлан пураш
Войти|Sign in|Керү|Пураш
Новый аккаунт|Create account|Теркәү|У аккаунт
Через Google|Continue with Google|Google аша|Google гоч
Электронная почта|Email|Электрон почта|Электрон почто
Пароль|Password|Серсүз|Пароль
Проверьте почту и пароль. Пароль при регистрации от 6 символов.|Check your email and password. Use 6+ characters to register.|Почта һәм серсүзне тикшерегез. Теркәлү өчен кимендә 6 тамга.|Почтам да парольым тергыза. Парольышто 6 пале гыч.
Вход через Google недоступен. Можно войти по почте.|Google sign-in unavailable. Use email instead.|Google аша кереп булмый. Почта аша керегез.|Google гоч пурымо ок лий. Почто гоч пурыза.
Вход через Google в игре пока не настроен. Можно войти по почте.|Google sign-in is not set up for this game yet. You can use email.|Уенда Google аша керү әлегә көйләнмәгән. Почта аша кереп була.|Модышышто Google гоч пурымо эше келыштарыме огыл. Почто гоч пураш лиеш.
Для этого сайта вход через Google не разрешён. Можно войти по почте.|Google sign-in is not allowed on this site. You can use email.|Бу сайтта Google аша керергә рөхсәт юк. Почта аша кереп була.|Тиде сайтыште Google гоч пураш ок лий. Почто гоч пураш лиеш.
Разрешите всплывающие окна для этого сайта и повторите вход.|Allow pop-ups for this site and try again.|Бу сайтка яңа тәрәзәләр ачарга рөхсәт бирегез һәм кабат кереп карагыз.|Тиде сайтлан у окна-влакым почаш йӧным пуыза да угыч пурен ончыза.
Проверьте подключение к интернету и повторите вход.|Check your internet connection and try again.|Интернетка тоташуны тикшерегез һәм кабат кереп карагыз.|Интернет дене ушым тергыза да угыч пурен ончыза.
Для этой почты уже есть аккаунт. Войдите с паролем.|An account already exists for this email. Sign in with your password.|Бу почта өчен аккаунт бар инде. Серсүз белән керегез.|Тиде почтылан аккаунт уло. Пароль дене пурыза.
Выйти|Sign out|Чыгу|Лекташ
Повторить|Retry|Кабатлау|Угыч
Перенести гостевой прогресс|Import guest progress|Кунак нәтиҗәләрен күчерү|Унан результатшым кусараш
Готово|Done|Әзер|Ямде
км|km|км|км
`);
  const tasks=['День 1','День 2','День 3','Три дня до Мельницы','До моста А-295','Крутые излучины','После половодья','Порог Мельница','Три дня здесь'];
  const dlg=document.createElement('dialog');
  dlg.id='river-log';
  dlg.setAttribute('aria-labelledby','log-heading');
  dlg.innerHTML=`<header><div><small></small><h2 id="log-heading"></h2></div><button id="diary-close" autofocus></button></header>
    <section><div class="marker"><b></b><span></span></div><progress max="50400"></progress><p></p></section>
    <details id="missions"><summary></summary><ul></ul></details>
    <div class="timeline">
      <h3 id="trip-heading"></h3>
      <p class="empty"></p>
      <ol aria-labelledby="trip-heading"></ol>
      <details id="older"><summary></summary><ol></ol></details>
    </div>
    <details id="devices" hidden><summary></summary><p></p><ol></ol></details>
    <footer><p role="status"></p><div class="choices"><button id="connect"></button><button id="merge"></button>
    <button id="retry"></button><button id="logout"></button></div>
    <form hidden><label><span></span><input name="email" type="email" autocomplete="username" required maxlength="254"></label>
    <label><span></span><input name="password" type="password" required minlength="6" maxlength="256" autocomplete="current-password"></label>
    <div class="choices"><button id="login"></button><button id="register"></button><button type="button" id="google"></button></div></form>
    <p class="notice" role="alert"></p></footer>`;
  const el=q=>dlg.querySelector(q), form=el('form');
  el('#missions').open=window.matchMedia('(min-width:521px) and (min-height:680px)').matches;
  function duration(ms){
    const s=Math.floor(ms/1000);
    return Math.floor(s/60)+':'+String(s%60).padStart(2,'0');
  }
  function paintHistory(){
    const format=new Intl.DateTimeFormat(i18n.lang,{dateStyle:'short',timeStyle:'short'});
    const count=state.history.length;
    el('#trip-heading').textContent=t('История сплава');
    el('.empty').hidden=count!==0;
    el('.empty').textContent=t('Здесь появятся вехи, стоянки и финиши.');
    const rows=state.history.map(e=>{
      const row=document.createElement('li'), title=document.createElement('span');
      const when=document.createElement('time'), detail=document.createElement('strong');
      when.dateTime=new Date(e.at).toISOString();
      when.textContent=format.format(e.at);
      if(e.mission){
        title.textContent=t(e.mission.startsWith('day')?'Стоянка':'Финиш')+' · '+t(tasks[missions.indexOf(e.mission)]);
        if(e.millis)detail.textContent=duration(e.millis);
      }else{
        title.textContent=t('Веха')+' '+e.checkpoint/600;
        detail.textContent=(e.checkpoint/1000).toLocaleString(i18n.lang)+' '+t('км');
      }
      row.append(title,when,detail);
      return row;
    });
    el('.timeline>ol').replaceChildren(...rows.slice(0,2));
    el('#older').hidden=count<=2;
    el('#older summary').textContent=t('Все записи')+' · '+count;
    el('#older ol').replaceChildren(...rows.slice(2));
    el('#devices').hidden=!signed()||state.devices.length<2;
    el('#devices summary').textContent=t('Устройства')+' · '+state.devices.length;
    el('#devices p').textContent=t('Каждый профиль браузера считается отдельным устройством.');
    el('#devices ol').replaceChildren(...state.devices.map(d=>{
      const row=document.createElement('li'), title=document.createElement('strong');
      title.textContent=t(platforms[d.platform])+' · '+t(browsers[d.browser])+
        (deviceId===d.id?' · '+t('Это устройство'):'');
      row.append(title);
      for(const [key,label] of [['first','Первый вход'],['last','Последний вход']]){
        const when=document.createElement('time');
        when.dateTime=new Date(d[key]).toISOString();
        when.textContent=t(label)+' · '+format.format(d[key]);
        row.append(when);
      }
      return row;
    }));
  }
  function paint(){
    if(!dlg.open)return;
    const guestData=read(guest);
    el('small').textContent=current?.email||t(signed()?'Дневник сплава':'Гость');
    el('h2').textContent=t('Дневник сплава');
    el('b').textContent=t('Вехи')+'   '+state.checkpoint/600+' / 84';
    el('.marker span').textContent=(state.checkpoint/1000).toLocaleString(i18n.lang)+' '+t('км');
    el('progress').value=state.checkpoint;
    el('section p').textContent=t('Метки через каждые 600 м. Вернуться к вехе можно из главного меню.');
    el('#missions summary').textContent=t('Пройдено')+'   '+state.missions.length+' / '+missions.length;
    el('ul').replaceChildren(...missions.map((id,i)=>{
      const li=document.createElement('li');
      li.className=state.missions.includes(id)?'yes':'';
      li.textContent=(li.className?'✓  ':'○  ')+t(tasks[i]);
      const prefix={journey:'ilet-a295-',bends:'bends-',flood:'flood-',mill:'campaign-mill-atlas-'}[id];
      if(prefix&&li.className){
        const times=Object.entries(state.records).filter(([k])=>k.startsWith(prefix)).map(([,ms])=>ms);
        if(times.length)li.textContent+=' · '+duration(Math.min(...times));
      }
      return li;
    }));
    paintHistory();
    const msg={local:'Сохранено в этом браузере',busy:'Синхронизация…',synced:'Сохранено в облаке',
      quota:'Дневной лимит исчерпан. Прогресс на устройстве. Синхронизация после',
      offline:signed()?'На устройстве. Повторим отправку при подключении.':'Сервер пока недоступен. Можно играть без входа.'};
    const until=status==='quota'&&pause?new Date(pause.until).toLocaleString(i18n.lang,
      {day:'numeric',month:'short',hour:'2-digit',minute:'2-digit'}):'';
    const stopped=status==='offline'&&signed()&&pause?.failures===delays.length;
    el('[role=status]').textContent=t(stopped?'На устройстве. Нажмите «Повторить» для синхронизации.':msg[status])+(until?' '+until:'');
    el('.notice').textContent=note?t(note.text)+(note.code?' ('+note.code+')':''):
      t(storageIssues.get(key)||(historyApi===false?
        'До обновления сервера история сплава и устройств хранится только в этом браузере.':''));
    for(const [id,label] of Object.entries({'diary-close':'Готово',connect:'Войти для синхронизации',login:'Войти',
      register:'Новый аккаунт',logout:'Выйти',merge:'Перенести гостевой прогресс',retry:'Повторить',google:'Через Google'}))
      el('#'+id).textContent=t(label);
    el('label span').textContent=t('Электронная почта');
    el('label+label span').textContent=t('Пароль');
    el('#connect').hidden=signed()||prompted;
    el('#merge').hidden=!current||covers(state,merge(state,guestData));
    el('#logout').hidden=!signed();
    el('#retry').hidden=status!=='offline';
    form.hidden=signed()||!prompted||!auth||status==='quota';
    for(const b of dlg.querySelectorAll('footer button'))b.disabled=busy;
  }
  function googleNotice(error){
    // Firebase messages and customData may contain account details.
    const code=typeof error?.code==='string'&&/^auth\/[a-z0-9-]{1,60}$/.test(error.code)?error.code:'';
    if(['auth/popup-closed-by-user','auth/cancelled-popup-request','auth/user-cancelled'].includes(code))return '';
    const messages={
      'auth/operation-not-allowed':'Вход через Google в игре пока не настроен. Можно войти по почте.',
      'auth/unauthorized-domain':'Для этого сайта вход через Google не разрешён. Можно войти по почте.',
      'auth/popup-blocked':'Разрешите всплывающие окна для этого сайта и повторите вход.',
      'auth/network-request-failed':'Проверьте подключение к интернету и повторите вход.',
      'auth/account-exists-with-different-credential':'Для этой почты уже есть аккаунт. Войдите с паролем.'
    };
    return {text:messages[code]||'Вход через Google недоступен. Можно войти по почте.',code};
  }
  async function login(method){
    if(busy||!auth)return;
    busy=true;note='';paint();
    try{
      let result;
      if(method==='google')result=await sdk.signInWithPopup(auth,new sdk.GoogleAuthProvider());
      else result=await sdk[method==='register'?'createUserWithEmailAndPassword':'signInWithEmailAndPassword'](
        auth,form.elements.email.value.trim(),form.elements.password.value);
      form.reset();change(result.user,false,true);
    }catch(error){
      note=method==='google'?googleNotice(error):{text:'Проверьте почту и пароль. Пароль при регистрации от 6 символов.'};
    }finally{busy=false;paint();}
  }
  for(const event of ['keydown','keyup','keypress','touchstart','touchend','touchmove','mousedown','mouseup','pointerdown','pointerup'])
    dlg.addEventListener(event,e=>e.stopPropagation());
  form.onsubmit=e=>{e.preventDefault();login(e.submitter?.id);};
  el('#google').onclick=()=>login('google');
  el('#connect').onclick=()=>{prompted=true;paint();resume();};
  el('#merge').onclick=()=>{state=merge(state,read(guest));put(key,state);paint();resume();};
  el('#retry').onclick=()=>resume(true);
  el('#logout').onclick=async()=>{
    busy=true;paint();
    try{if(auth)await sdk.signOut(auth);prompted=false;change(null);}
    catch(_){status='offline';}
    finally{busy=false;paint();}
  };
  el('#diary-close').onclick=()=>dlg.close();
  dlg.onclose=()=>{form.reset();note='';};
  document.body.append(dlg);
  const legacy=new Map();
  window.ushuProfile={
    show(){if(!dlg.open)dlg.showModal();paint();if(signed())resume();},
    signedIn:signed,checkpoint:()=>state.checkpoint,save,
    best(name){
      if(state.records[name])return state.records[name];
      if(signed())return 0;
      if(!legacy.has(name)){
        let ms=0;
        try{ms=Math.round(Number(localStorage.getItem('UshutRace1:'+name+'f'))*1000)||0;}catch(_){}
        legacy.set(name,ms);
      }
      return legacy.get(name);
    }
  };
  if(signed())resume();
})();
