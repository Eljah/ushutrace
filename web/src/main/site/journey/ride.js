'use strict';
(() => {
  const get = id => document.getElementById(id);
  const launch = get('launch'), progress = get('stream'), loading = get('loading');
  const cards = [...launch.querySelectorAll('[data-full]')], dialog = get('photo');
  const full = get('full'), small = get('small'), status = get('status');
  const album = new URL(location.href).searchParams.get('view') === 'journey';
  let ready = false, failed = false, arriving = false, index = 0, fraction = 0, down = null;
  const preview = card => card.querySelector('img');
  // Use the same cache revision for the preview and its full-size print.
  const source = card => preview(card).src.replace(/-small\.webp(?=\?|$)/, '.webp');

  function show(i) {
    zoom(false);
    index = (i + cards.length) % cards.length;
    const card = cards[index];
    get('number').textContent = (index+1) + ' / ' + cards.length;
    get('caption').textContent = card.textContent.trim();
    small.src = preview(card).src;
    full.hidden = true;
    full.src = source(card);
    if (!dialog.open) dialog.showModal();
  }
  full.onload = () => { full.hidden = false; };
  // Keep the small copy in view if the large image cannot be retrieved.
  full.onerror = () => { full.hidden = true; };
  for (const [i,card] of cards.entries()) {
    card.onclick = () => show(i);
    preview(card).onerror = () => { card.classList.add('missing'); };
    if (preview(card).complete && !preview(card).naturalWidth) card.classList.add('missing');
  }
  get('prev').onclick = () => show(index-1);
  get('next').onclick = () => show(index+1);
  get('close').onclick = () => dialog.close();
  dialog.onclose = () => {
    full.removeAttribute('src');
    if (ready && !album) enterGame();
  };
  dialog.onkeydown = e => {
    if (e.target.matches('[data-locale]')) return;
    if (e.key === 'ArrowRight' || e.key === 'ArrowLeft') {
      e.preventDefault();
      show(index + (e.key === 'ArrowRight' ? 1 : -1));
    }
  };
  // LibGDX listens to keyboard events on document even with a modal above its canvas.
  for (const key of ['keydown','keypress','keyup']) launch.addEventListener(key,e => e.stopPropagation());
  const picture = get('picture'), magnify = get('zoom');
  function zoom(active, x=.5, y=.5) {
    picture.classList.toggle('detail',active);
    magnify.textContent = active ? '−' : '+';
    magnify.setAttribute('aria-pressed',String(active));
    magnify.setAttribute('aria-label',ushut.t(active ? 'Уменьшить' : 'Увеличить'));
    if (!active) return;
    const w = picture.clientWidth, h = picture.clientHeight;
    // Fill a portrait phone vertically. On a laptop, double the fitted view.
    const fit = Math.min(w,1.5*h), width = Math.max(w,h*1.5,2*fit);
    picture.style.setProperty('--width',width+'px');
    picture.style.setProperty('--height',width/1.5+'px');
    picture.scrollLeft = width*x - w/2;
    picture.scrollTop = width*y/1.5 - h/2;
  }
  magnify.onclick = () => zoom(!picture.classList.contains('detail'));
  const rotate = new ResizeObserver(() => {
    if (dialog.open && picture.classList.contains('detail')) zoom(true);
  });
  rotate.observe(picture);
  picture.onpointerdown = e => {
    down = e.isPrimary ? [e.clientX,e.clientY,picture.scrollLeft,picture.scrollTop] : null;
    if (down) picture.setPointerCapture(e.pointerId);
  };
  picture.onpointercancel = () => { down = null; };
  picture.onpointermove = e => {
    if (!down || !picture.classList.contains('detail')) return;
    picture.scrollLeft = down[2]+down[0]-e.clientX;
    picture.scrollTop = down[3]+down[1]-e.clientY;
  };
  picture.onpointerup = e => {
    if (!down) return;
    const x = e.clientX - down[0], y = e.clientY - down[1];
    down = null;
    const active = picture.classList.contains('detail');
    if (Math.abs(x)+Math.abs(y)<8) {
      const box = picture.getBoundingClientRect(), fit = Math.min(box.width,box.height*1.5);
      zoom(!active,.5+(e.clientX-box.left-box.width/2)/fit,.5+(e.clientY-box.top-box.height/2)*1.5/fit);
    } else if (!active && Math.abs(x)>44 && Math.abs(x)>1.5*Math.abs(y)) {
      show(index + (x<0 ? 1 : -1));
    }
  };
  function languageChanged(event) {
    if (failed) status.textContent = ushut.t(failed);
    if (dialog.open) {
      get('caption').textContent = cards[index].textContent.trim();
      magnify.setAttribute('aria-label',ushut.t(picture.classList.contains('detail')?'Уменьшить':'Увеличить'));
    }
    if (ushutTrip.setGameLanguage) ushutTrip.setGameLanguage(event.detail);
  }
  document.addEventListener('ushut:language',languageChanged);

  function enterGame() {
    if (!ready || failed || !launch.isConnected) return;
    if (dialog.open) dialog.close();
    rotate.disconnect();
    document.removeEventListener('ushut:language',languageChanged);
    ushut.releaseLauncher();
    launch.remove();
    delete window.ushutTrip;
    const canvas = document.querySelector('canvas');
    if (canvas) canvas.focus({preventScroll:true});
  }
  get('enter').onclick = get('play').onclick = enterGame;

  function stop() {
    get('paz').querySelector('img').src = 'journey/paz.svg#still';
  }
  function error(message) {
    if (failed) return;
    failed = message;
    stop();
    launch.classList.add('error');
    progress.hidden = true;
    get('help').hidden = false;
    status.textContent = ushut.t(message);
  }
  const noGL = 'Игра требует WebGL. Включите аппаратное ускорение в настройках браузера.';
  const failure = 'Не удалось загрузить игру. Обновите страницу.';
  function move(ratio) {
    if (failed || !Number.isFinite(ratio)) return;
    fraction = Math.max(fraction, Math.min(ratio,1));
    progress.value = fraction;
    launch.style.setProperty('--at', (fraction*100) + '%');
    loading.querySelector('strong').textContent = Math.floor(fraction*100) + '%';
  }
  // The assets finish before GWT initializes its WebGL context and first frame.
  function update(ratio,done) {
    if (failed || arriving) return;
    move(done ? 1 : Math.min(ratio,.99));
    if (!done) return;
    arriving = true;
    requestAnimationFrame(() => requestAnimationFrame(() => {
      if (failed) return;
      ready = true;
      stop();
      launch.classList.add('ready');
      loading.hidden = true;
      get('enter').hidden = get('play').hidden = false;
      // Don't remove a native language picker while the player is using it.
      if (!dialog.open && !album && !launch.querySelector('[data-locale]:focus')) enterGame();
    }));
  }
  function supportsWebGL() {
    const canvas = document.createElement('canvas');
    canvas.width = canvas.height = 1;
    try {
      const gl = canvas.getContext('webgl') || canvas.getContext('experimental-webgl');
      if (!gl) return false;
      const ext = gl.getExtension('WEBGL_lose_context');
      if (ext) ext.loseContext();
      return true;
    } catch (_) { return false; }
  }
  window.ushutTrip = {update, error};
  if (album) {
    const selected = cards.findIndex(card => location.hash === '#' + card.dataset.full);
    if (selected >= 0) show(selected);
  }
  if (!supportsWebGL()) return error(noGL);
  // All three thumbnails are requested by the HTML preload scanner. Don't let
  // an unreachable optional image hold up the actual game on a poor connection.
  const first = cards.map(card => {
    const img = preview(card);
    if (img.complete) return Promise.resolve();
    return new Promise(resolve => {
      img.addEventListener('load',resolve,{once:true});
      img.addEventListener('error',resolve,{once:true});
    });
  });
  Promise.race([Promise.all(first), new Promise(resolve => setTimeout(resolve,1800))]).then(() => {
    const client = document.createElement('script');
    client.src = 'ushu/ushu.nocache.js?v=journal1';
    client.onerror = () => error(failure);
    document.body.appendChild(client);
  });
})();
