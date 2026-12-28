'use strict';
// Shared by the GWT launcher, atlas and illustration pages. Each page loads only its own labels.
window.ushut = (() => {
  const names = {mhr:'Марий',tt:'Татарча',ru:'Русский',en:'English'};
  // Dictionary columns keep their original order independently of the menu.
  const column = {ru:0,en:1,tt:2,mhr:3};
  const label = {mhr:'Йылме',tt:'Тел',ru:'Язык',en:'Language'};
  const codes = Object.keys(names), dict = new Map(), key = 'ushut.language';
  const url = new URL(location.href);
  let lang = url.searchParams.get('lang');
  if (!lang) try { lang = localStorage.getItem(key); } catch (_) {}
  if (lang === 'chm' || lang === 'mar') lang = 'mhr';
  if (!codes.includes(lang)) lang = 'ru';
  const normalize = s => s.trim().replace(/\s+/g,' ');
  function set(code) {
    lang = code;
    document.documentElement.lang = code;
    try { localStorage.setItem(key,code); } catch (_) {}
  }
  set(lang);
  function add(rows) {
    for (const line of rows.trim().split('\n')) {
      if (!line.trim()) continue;
      const row = line.split('|').map(s=>s.trim());
      if (row.length !== 4 || row.some(x=>!x)) throw Error('Invalid translation: '+line);
      dict.set(normalize(row[0]),row);
    }
  }
  function t(s) {
    if (!s || lang === 'ru') return s;
    const row = dict.get(normalize(s));
    return row ? s.replace(/\S[\s\S]*\S|\S/,()=>row[column[lang]]) : s;
  }
  function select(code) {
    if (!codes.includes(code)) return;
    set(code);
    const target = new URL(location.href);
    target.searchParams.set('lang',lang);
    history.replaceState(history.state,'',target);
    if (dict.has('Загрузка')) updateLauncher();
    if (document.querySelector('main#launch')) {
      for (const show of launchLabels) show();
      for (const el of document.querySelectorAll('[data-locale]')) {
        el.value = lang;
        el.setAttribute('aria-label',label[lang]);
      }
      document.dispatchEvent(new CustomEvent('ushut:language',{detail:lang}));
    }
  }
  const title = document.title, meta = document.querySelector('meta[name="description"]');
  const description = meta && meta.content;
  function updateLauncher() {
    document.title = t(title);
    if (meta) meta.content = t(description);
    const progress = document.getElementById('stream');
    if (progress) progress.setAttribute('aria-label',t('Загрузка'));
  }
  // Keep the Russian source of each static label until the album closes.
  // Switching language must not restart the asset transfer or reset progress.
  const launchLabels = [];
  function mount() {
    const launch = document.querySelector('main#launch');
    const walker = document.createTreeWalker(document.documentElement,NodeFilter.SHOW_TEXT);
    while (walker.nextNode()) {
      const node = walker.currentNode;
      if (!node.parentElement.closest('style,script,noscript,code,[translate=no]')) {
        const original = node.nodeValue;
        if (launch && launch.contains(node) && dict.has(normalize(original)))
          launchLabels.push(() => {node.nodeValue=t(original);});
        const v = t(original);
        if (v !== node.nodeValue) node.nodeValue = v;
      }
    }
    for (const attr of ['alt','title','aria-label','placeholder']) {
      for (const el of document.querySelectorAll('['+attr+']')) {
        const original = el.getAttribute(attr);
        if (launch && launch.contains(el) && dict.has(normalize(original)))
          launchLabels.push(() => el.setAttribute(attr,t(original)));
        el.setAttribute(attr,t(original));
      }
    }
    if (meta) meta.content = t(description);
    for (const a of document.links) {
      if (a.origin!==location.origin || a.hasAttribute('download') || !/(\/|\.html)$/.test(a.pathname) ||
          a.getAttribute('href').startsWith('#')) continue;
      const target = new URL(a.href);
      target.searchParams.set('lang',lang);
      a.href = target.href;
    }
    const hosts = document.querySelectorAll('[data-languages]');
    for (const host of hosts.length?hosts:[document.querySelector('nav')]) chooserAt(host,launch);
  }
  function chooserAt(host,launch) {
    if (!host || host.querySelector('[data-locale]')) return;
    const chooser = document.createElement('select');
    chooser.dataset.locale = '';
    if (!launch) chooser.style.cssText = 'width:auto;max-width:106px;min-width:0;padding:5px 4px;border:1px solid #94ada7;border-radius:8px;background:#173e3d;color:#fff6d9;font:600 14px Arial,sans-serif;cursor:pointer';
    chooser.setAttribute('aria-label',label[lang]);
    for (const code of codes) {
      const option = new Option(names[code],code,false,code===lang);
      option.lang = code;
      chooser.add(option);
    }
    chooser.addEventListener('change',()=>{
      select(chooser.value);
      if (!launch) location.reload();
    });
    host.append(chooser);
  }
  return {get lang(){return lang;},add,t,select,mount,updateLauncher,releaseLauncher(){launchLabels.length=0;}};
})();
