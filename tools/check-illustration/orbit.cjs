const assert = require('node:assert/strict');
const fs = require('node:fs');
const { chromium } = require('playwright');

function startProbe() {
  // GWT can request an opaque drawing buffer. Keep its alpha for direct measurement.
  const create = HTMLCanvasElement.prototype.getContext;
  const contexts = [];
  HTMLCanvasElement.prototype.getContext = function(type, options) {
    if (!type.includes('webgl')) return create.apply(this, arguments);
    const gl = create.call(this, type, { ...options, alpha: true });
    if (gl) contexts.push(gl);
    return gl;
  };

  const size = 320;
  const rows = [], joints = [];
  const torso = new Uint8Array(size * size * 4), shoulders = new Uint8Array(torso.length);
  let last, gl;

  // Probe the two sewn pieces and the first 23% of each upper arm.
  // Pixel centres in a 5 px radius of the attachment lines must be covered.
  function coverage(hip, neck, root, elbow) {
    const seam = neck.map((v,i) => .63*v + .18*hip[i] + .19*root[i]);
    const fold = neck.map((v,i) => .46*v + .31*hip[i] + .23*root[i]);
    const sleeve = root.map((v,i) => .77*v + .23*elbow[i]);
    let minAlpha = 255;
    for (const [a,b] of [[seam,root], [fold,sleeve], [root,sleeve]]) {
      const dx = b[0]-a[0], dy = b[1]-a[1], length2 = dx*dx + dy*dy;
      for (let y=Math.floor(Math.min(a[1],b[1])-5); y<=Math.max(a[1],b[1])+5; ++y) {
        for (let x=Math.floor(Math.min(a[0],b[0])-5); x<=Math.max(a[0],b[0])+5; ++x) {
          const u = x+.5-a[0], v = y+.5-a[1];
          const t = length2 ? Math.max(0,Math.min(1,(u*dx+v*dy)/length2)) : 0;
          if ((u-t*dx)**2 + (v-t*dy)**2 > 25) continue;
          if (x<0 || y<0 || x>=size || y>=size) throw Error('Shoulder outside probe');
          minAlpha = Math.min(minAlpha, shoulders[4*(y*size+x)+3]);
        }
      }
    }
    return minAlpha;
  }

  function capture(angle) {
    if (!gl) {
      gl = contexts.find(c => c.canvas.isConnected && c.drawingBufferWidth===1280 && c.drawingBufferHeight===720);
      if (!gl || !gl.getContextAttributes().alpha || gl.getParameter(gl.DEPTH_BITS)<16)
        throw Error('Expected a 1280×720 WebGL buffer with alpha and depth');
    }
    if (angle!==rows.length || joints.length!==6) throw Error('Incomplete frame');
    gl.readPixels(160,200,size,size,gl.RGBA,gl.UNSIGNED_BYTE,torso);
    gl.readPixels(800,200,size,size,gl.RGBA,gl.UNSIGNED_BYTE,shoulders);
    if (gl.getError()!==gl.NO_ERROR) throw Error('WebGL readback failed');

    let area=0, x=0, y=0, rgb=0;
    for (let i=0, j=0; i<torso.length; i+=4, ++j) {
      const alpha = torso[i+3]/255;
      const col = j%size, row = Math.floor(j/size);
      if (alpha && (col===0 || row===0 || col===size-1 || row===size-1))
        throw Error('Vest outside probe');
      area+=alpha;
      x+=alpha*col;
      y+=alpha*row;
      if (last) for (let c=0; c<3; ++c) rgb+=Math.abs(torso[i+c]-last[i+c]);
    }
    if (area<500 || area>20000) throw Error('Unexpected vest coverage');
    if (last) rgb=100*rgb/(3*255*(area+rows.at(-1).area)/2);
    else last = new Uint8Array(torso.length);
    last.set(torso);
    const [hip,neck,si,ei,so,eo] = joints.splice(0).map(([x,y]) => [x-800,y-200]);
    rows.push({angle,area,x:x/area,y:y/area,rgb,
      inner:coverage(hip,neck,si,ei), outer:coverage(hip,neck,so,eo)});
  }

  window.illustrationQA = { rows, joints, capture: angle => {
    try { capture(angle); }
    catch (error) { window.illustrationQA.error ||= String(error); }
  }};
}

function report(phase, frames) {
  assert.equal(frames.length,361);
  const rows = frames.slice(1);
  for (const [i,r] of rows.entries()) {
    const a = frames[i], b = i ? frames[i-1] : frames[359];
    r.shift = Math.hypot(r.x-a.x, r.y-a.y);
    r.accel = Math.hypot(r.x-2*a.x+b.x, r.y-2*a.y+b.y);
    r.areaChange = 200*Math.abs(r.area-a.area)/(r.area+a.area);
  }
  fs.writeFileSync(phase+'.json', JSON.stringify(frames, null, 2));
  const peak = key => rows.reduce((p,r) => p[key]>r[key] ? p : r);
  const gaps = rows.filter(r => r.inner===0 || r.outer===0);
  console.log(phase, ['shift','accel','areaChange','rgb'].map(key =>
    key+'='+peak(key)[key].toFixed(3)+' @ '+peak(key).angle+'°').join(', '), 'gaps='+gaps.length);
  assert(Math.abs(frames[0].area-frames[360].area)<2, 'Different area after a full turn');
  assert.equal(gaps.length,0,'Transparent shoulder pixels at '+gaps.map(r=>r.angle).join(', '));
  assert(peak('shift').shift<1, 'Vest centre shifted by at least 1 px');
  assert(peak('accel').accel<.5, 'Abrupt change in centre motion');
  assert(peak('areaChange').areaChange<1.5, 'Vest area changed by at least 1.5%');
}

(async()=>{
  const browser = await chromium.launch({executablePath:process.env.CHROMIUM_PATH,
    args:['--disable-dev-shm-usage','--enable-unsafe-swiftshader','--ignore-gpu-blocklist','--use-angle=swiftshader']});
  try {
    for (const phase of [0,.25,.45,.626,-.3,-.5,-.78]) {
      const page = await browser.newPage({viewport:{width:1280,height:720}});
      const errors = [];
      page.on('pageerror', e => errors.push(e.message));
      page.on('response', r => {if (r.status()>=400) errors.push(r.status()+' '+r.url());});
      await page.addInitScript(startProbe);
      const move = phase<0 ? 'reverse' : 'forward';
      await page.goto('http://127.0.0.1:'+process.env.PORT+'/?view=compare&angle=0&phase='+Math.abs(phase)+'&move='+move);
      await page.waitForFunction(() => illustrationQA.error || illustrationQA.rows.length===361, null, {timeout:90000});
      const {rows,error} = await page.evaluate(() => ({rows:illustrationQA.rows, error:illustrationQA.error}));
      assert(!error,error);
      assert.deepEqual(errors,[]);
      report(move+'-'+Math.abs(phase), rows);
      await page.close();
    }
  } finally { await browser.close(); }
})().catch(e=>{console.error(e);process.exitCode=1});
