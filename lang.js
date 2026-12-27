'use strict';
// Shared by the GWT launcher, atlas and illustration pages. Each page loads only its own labels.
window.ushut = (() => {
  const names = {ru:'Русский',en:'English',tt:'Татар',mhr:'Марий'};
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
    return row ? s.replace(/\S[\s\S]*\S|\S/,()=>row[codes.indexOf(lang)]) : s;
  }
  function select(code) {
    if (!codes.includes(code)) return;
    set(code);
    const target = new URL(location.href);
    target.searchParams.set('lang',lang);
    history.replaceState(history.state,'',target);
    if (dict.has('Загрузка')) updateLauncher();
  }
  const title = document.title, meta = document.querySelector('meta[name="description"]');
  const description = meta && meta.content;
  function updateLauncher() {
    document.title = t(title);
    if (meta) meta.content = t(description);
    const progress = document.getElementById('stream');
    if (progress) progress.setAttribute('aria-label',t('Загрузка'));
  }
  function mount() {
    const walker = document.createTreeWalker(document.documentElement,NodeFilter.SHOW_TEXT);
    while (walker.nextNode()) {
      const node = walker.currentNode;
      if (!node.parentElement.closest('style,script,noscript,code,[translate=no]')) {
        const v = t(node.nodeValue);
        if (v !== node.nodeValue) node.nodeValue = v;
      }
    }
    for (const attr of ['alt','title','aria-label','placeholder']) {
      for (const el of document.querySelectorAll('['+attr+']')) el.setAttribute(attr,t(el.getAttribute(attr)));
    }
    if (meta) meta.content = t(description);
    for (const a of document.links) {
      if (a.origin!==location.origin || a.hasAttribute('download') || !/(\/|\.html)$/.test(a.pathname) ||
          a.getAttribute('href').startsWith('#')) continue;
      const target = new URL(a.href);
      target.searchParams.set('lang',lang);
      a.href = target.href;
    }
    const host = document.querySelector('[data-languages]') || document.querySelector('nav');
    if (!host || host.querySelector('[data-locale]')) return;
    const chooser = document.createElement('select');
    chooser.dataset.locale = '';
    chooser.style.cssText = 'width:auto;max-width:106px;min-width:0;padding:5px 4px;border:1px solid #94ada7;border-radius:8px;background:#173e3d;color:#fff6d9;font:600 14px system-ui;cursor:pointer';
    chooser.setAttribute('aria-label',['Язык','Language','Тел','Йылме'][codes.indexOf(lang)]);
    for (const code of codes) {
      const option = new Option(names[code],code,false,code===lang);
      option.lang = code;
      chooser.add(option);
    }
    chooser.addEventListener('change',()=>{
      select(chooser.value);
      location.reload();
    });
    host.append(chooser);
  }
  return {get lang(){return lang;},add,t,select,mount,updateLauncher};
})();
