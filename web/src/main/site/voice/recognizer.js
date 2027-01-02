// Dedicated worker. Receives one endpointed mono PCM16 utterance at 16 kHz.
// No microphone access here. The only requests are the seven local model files.
'use strict';

const RATE = 16000, HOP = 160, WINDOW = 400, FFT = 512, BANDS = 40, HIDDEN = 128;
const actors = ['ләйсән', 'булат', 'аня', 'егор', 'илдар', 'зилә', 'глеб',
  'аида', 'гөлназ', 'суллар', 'уңнар', 'барыгыз', 'бергә'];
const actions = ['алга', 'табан'];
const phrases = actors.flatMap(a => actions.map(b => a + ' ' + b));
const INPUTS = 6*HIDDEN + 12*8 + 1, ACTIONS = 7, BASE = phrases.length, SPECIAL = BASE + 12;
const CLASSES = SPECIAL + ACTIONS - 3;
const hann = Float64Array.from({length: WINDOW}, (_, i) => .5 - .5 * Math.cos(2*Math.PI*i/WINDOW));
const cos = Float64Array.from({length: FFT/2}, (_, i) => Math.cos(-2*Math.PI*i/FFT));
const sin = Float64Array.from({length: FFT/2}, (_, i) => Math.sin(-2*Math.PI*i/FFT));
const reversed = Uint16Array.from({length: WINDOW}, (_, i) => {
  let k = (FFT-WINDOW)/2 + i, rev = 0;
  for (let bit = FFT/2; bit; bit >>= 1, k >>= 1) rev |= (k & 1) * bit;
  return rev;
});

// Each bin contributes to at most two triangles. Store only nonzero weights.
function makeBank() {
  const low = Math.log1p(50/700), high = Math.log1p(7600/700);
  const edges = Float64Array.from({length: BANDS+2}, (_, i) =>
    700 * Math.expm1(low + i*(high-low)/(BANDS+1)));
  const bins = [], bands = [], weights = [];
  for (let k = 0; k <= FFT/2; ++k) {
    const hz = k * RATE / FFT;
    for (let j = 0; j < BANDS; ++j) {
      const weight = Math.min((hz-edges[j])/(edges[j+1]-edges[j]),
                              (edges[j+2]-hz)/(edges[j+2]-edges[j+1]));
      if (weight > 0) {
        bins.push(k);
        bands.push(j);
        weights.push(weight);
      }
    }
  }
  return {bin: Uint16Array.from(bins), band: Uint8Array.from(bands),
          weight: Float64Array.from(weights)};
}
const bank = makeBank();

// Input is real and already in bit-reversed order.
function fft(re, im) {
  for (let half = 1; half < FFT; half *= 2) {
    const stride = FFT / (2*half);
    for (let base = 0; base < FFT; base += 2*half) {
      for (let j = 0; j < half; ++j) {
        const a = base+j, b = a+half, k = j*stride;
        const x = re[b]*cos[k] - im[b]*sin[k];
        const y = re[b]*sin[k] + im[b]*cos[k];
        re[b] = re[a] - x;
        im[b] = im[a] - y;
        re[a] += x;
        im[a] += y;
      }
    }
  }
}

// Matches voice-lab LogMels. Include the final frame in the normalization,
// then average consecutive pairs. Word windows are masked AFTER normalization.
function features(pcm, center, size) {
  const signal = new Float32Array(size), start = center - size/2;
  let sum = 0;
  for (let i = Math.max(0, -start); i < size && start+i < pcm.length; ++i) {
    signal[i] = pcm[start+i] / 32768;
    sum += signal[i];
  }
  const mean = Math.fround(sum / size), alpha = Math.fround(.97);
  for (let i = size-1; i > 0; --i)
    signal[i] = Math.fround(signal[i]-mean) - Math.fround(alpha*Math.fround(signal[i-1]-mean));
  signal[0] -= mean;

  const re = new Float64Array(FFT), im = new Float64Array(FFT);
  const frames = 1 + size / HOP, mel = new Float64Array(frames*BANDS);
  const {bin, band, weight} = bank;
  let peak = 0;
  for (let t = 0; t < frames; ++t) {
    re.fill(0);
    im.fill(0);
    const offset = t*HOP - WINDOW/2;
    for (let i = Math.max(0, -offset); i < WINDOW && offset+i < size; ++i)
      re[reversed[i]] = signal[offset+i] * hann[i];
    fft(re, im);
    for (let i = 0; i < bin.length; ++i) {
      const k = bin[i], j = t*BANDS + band[i];
      mel[j] += weight[i] * (re[k]*re[k] + im[k]*im[k]);
      if (mel[j] > peak) peak = mel[j];
    }
  }

  signal.fill(0);
  const floor = peak*1e-7 + 1e-12;
  sum = 0;
  for (let i = 0; i < mel.length; ++i) {
    mel[i] = Math.log(Math.max(floor, mel[i]));
    sum += mel[i];
  }
  const avg = sum / mel.length;
  let variance = 0;
  for (let i = 0; i < mel.length; ++i) variance += (mel[i]-avg)*(mel[i]-avg);
  const scale = Math.sqrt(variance/mel.length) + .001;
  const out = new Float32Array((frames-1)/2 * BANDS);
  for (let t = 0; t < (frames-1)/2; ++t) {
    if (size === RATE && (t < 12 || t >= 37)) continue;
    for (let j = 0; j < BANDS; ++j) {
      const k = 2*t*BANDS+j;
      out[t*BANDS+j] = (.5*(mel[k]+mel[k+BANDS])-avg)/scale;
    }
  }
  return out;
}

// Interleave four GRU output rows at load time to reuse each input sample.
function interleave(rows, n) {
  const out = new Float32Array(rows.length);
  for (let i = 0; i < rows.length; i += 4*n)
    for (let j = 0; j < n; ++j)
      for (let k = 0; k < 4; ++k) out[i+4*j+k] = rows[i+k*n+j];
  return out;
}

function affine(w, bias, x, offset, n, out) {
  let p = 0;
  for (let row = 0; row < out.length; row += 4) {
    let a = bias[row], b = bias[row+1], c = bias[row+2], d = bias[row+3];
    for (let j = offset; j < offset+n; ++j) {
      const v = x[j];
      a += v*w[p++];
      b += v*w[p++];
      c += v*w[p++];
      d += v*w[p++];
    }
    out[row] = a;
    out[row+1] = b;
    out[row+2] = c;
    out[row+3] = d;
  }
}

function step(layer, x, offset, h, a, b) {
  affine(layer.wi, layer.bi, x, offset, layer.n, a);
  affine(layer.wh, layer.bh, h, 0, HIDDEN, b);
  // PyTorch gate order is reset, update, new.
  for (let i = 0; i < HIDDEN; ++i) {
    const j = HIDDEN+i, k = 2*HIDDEN+i;
    const r = 1/(1+Math.exp(-a[i]-b[i]));
    const z = 1/(1+Math.exp(-a[j]-b[j]));
    const candidate = Math.tanh(a[k] + r*b[k]);
    h[i] = candidate + z*(h[i]-candidate);
  }
}

function classify(model, features, embedding, offset, length = 0) {
  const bottom = new Float32Array(HIDDEN), top = new Float32Array(HIDDEN);
  const pooled = new Float32Array(HIDDEN);
  const a = new Float32Array(HIDDEN*3), b = new Float32Array(HIDDEN*3);
  const counts = [0, 0, 0], frames = features.length / BANDS;
  for (let t = 0; t < features.length; t += BANDS) {
    step(model.bottom, features, t, bottom, a, b);
    step(model.top, bottom, 0, top, a, b);
    const pos = (2*t/BANDS + 1 - frames)*HOP;
    if (length && 2*pos >= -length && 2*pos < length) {
      const part = pos < 0 ? 0 : 4*pos < length ? 1 : 2;
      ++counts[part];
      for (let i = 0; i < HIDDEN; ++i) embedding[(3+part)*HIDDEN+i] += bottom[i];
    }
    for (let i = 0; i < HIDDEN; ++i) pooled[i] += top[i];
  }
  for (let i = 0; i < HIDDEN; ++i) pooled[i] /= frames;
  if (embedding) embedding.set(pooled, offset);
  for (let j = 0; j < 3; ++j) if (counts[j])
    for (let i = 0; i < HIDDEN; ++i) embedding[(3+j)*HIDDEN+i] /= counts[j];
  return output(model, pooled);
}

function output(model, pooled) {
  const logits = new Float64Array(model.bias.length);
  let peak = -Infinity;
  for (let j = 0; j < logits.length; ++j) {
    let v = model.bias[j];
    for (let i = 0; i < pooled.length; ++i) v += model.weights[pooled.length*j+i] * pooled[i];
    logits[j] = v;
    peak = Math.max(peak, v);
  }
  // Normalize over every class (including background) before masking to the crew.
  let sum = 0;
  for (let i = 0; i < logits.length; ++i) sum += Math.exp(logits[i]-peak);
  const norm = Math.log(sum);
  for (let i = 0; i < logits.length; ++i) logits[i] = logits[i] - peak - norm;
  return logits;
}

function recognize([mixed, balanced, whole, head], pcm) {
  if (!(pcm instanceof Int16Array) || pcm.length > RATE*10) throw Error('Invalid PCM');
  const scores = new Float64Array(CLASSES);
  const energy = new Float64Array(Math.ceil(pcm.length / HOP));
  let peak = 0;
  for (let i = 0; i < pcm.length; ++i) {
    const frame = Math.floor(i/HOP);
    energy[frame] += pcm[i]*pcm[i];
    peak = Math.max(peak, energy[frame]);
  }
  if (peak === 0) return scores.fill(-1e9);
  let first = 0, last = energy.length-1;
  while (energy[first] <= peak*.0025) first++;
  while (energy[last] <= peak*.0025) last--;
  const at = percent => first*HOP + Math.floor((last-first+1)*HOP*percent/100);
  const who = features(pcm, at(26), RATE), what = features(pcm, at(76), RATE);
  const embedding = new Float32Array(INPUTS);
  const length = (last-first+1)*HOP;
  for (const net of [mixed, balanced]) {
    const actor = classify(net, who);
    const action = classify(net, what, embedding, net === mixed ? 0 : HIDDEN);
    for (let i = 0; i < BASE; ++i)
      scores[i] += .5 * (actor[net.actors[i>>1]] + action[net.actions[i%2]]);
    for (let i = BASE; i < SPECIAL; ++i) scores[i] += .5 * actor[net.actors[i-BASE]];
  }
  const full = features(pcm, at(50), RATE*2);
  const call = classify(whole, full, embedding, 2*HIDDEN, length);
  for (let j = 0; j < 12; ++j) {
    const t = Math.min(full.length/BANDS-1, full.length/(2*BANDS) + Math.floor((2*j+1)*length/(96*HOP)));
    for (let b = 0; b < BANDS; ++b)
      embedding[6*HIDDEN+j*8+Math.floor(b/5)] += Math.fround(full[t*BANDS+b]*Math.fround(.2));
  }
  for (let i = 0; i < 12; ++i)
    scores[BASE+i] += .5 * Math.max(call[whole.phrases[2*i]], call[whole.phrases[2*i+1]]);
  for (let i = 0; i < BASE; ++i) scores[i] += call[whole.phrases[i]];
  embedding[INPUTS-1] = length/RATE;
  const action = output(head, embedding);
  function normalize(start, end, weight) {
    const max = Math.max(...scores.subarray(start, end));
    for (let i = start; i < end; ++i) scores[i] = scores[i] - max + weight;
  }
  normalize(0, BASE, Math.max(action[0],action[1]));
  normalize(BASE, SPECIAL, action[2]);
  scores.set(action.subarray(3), SPECIAL);
  if (!scores.every(Number.isFinite)) throw Error('Invalid scores');
  return scores;
}

async function load(name) {
  async function read(ext) {
    const url = new URL(name + (name === 'actions' ? '.' : '-128.') + ext, self.location.href);
    url.search = self.location.search;
    const response = await fetch(url, {mode: 'same-origin'});
    if (!response.ok) throw Error('Missing model file');
    return ext === 'bin' ? response.arrayBuffer() : response.text();
  }
  if (name === 'actions') {
    const data = new DataView(await read('bin'));
    if (data.byteLength !== 8+4*ACTIONS*(INPUTS+1) ||
        data.getInt32(0,true) !== INPUTS || data.getInt32(4,true) !== ACTIONS)
      throw Error('Invalid action layer');
    const params = Float32Array.from({length: ACTIONS*(INPUTS+1)}, (_,i) => data.getFloat32(8+4*i,true));
    if (!params.every(Number.isFinite)) throw Error('Invalid action weights');
    return {weights:params.subarray(0, INPUTS*ACTIONS), bias:params.subarray(INPUTS*ACTIONS)};
  }
  const [bytes, text] = await Promise.all([read('bin'), read('labels')]);
  const labels = text.trim().split(/\r?\n/);
  const classes = name === 'whole' ? 44 : 18;
  const header = new DataView(bytes);
  const count = 3*HIDDEN*(BANDS+3*HIDDEN+4) + (HIDDEN+1)*classes;
  if (labels.length !== classes || new Set(labels).size !== classes ||
      header.getInt32(0,true) !== HIDDEN || header.getInt32(4,true) !== classes ||
      bytes.byteLength !== 8+4*count) throw Error('Invalid model');
  function index(label) {
    const i = labels.indexOf(label);
    if (i < 0) throw Error('Missing class');
    return i;
  }
  let offset = 8;
  function readFloats(n) {
    const result = new Float32Array(n);
    for (let i = 0; i < n; ++i, offset += 4) result[i] = header.getFloat32(offset, true);
    if (!result.every(Number.isFinite)) throw Error('Invalid weights');
    return result;
  }
  function layer(n) {
    const m = 3*HIDDEN;
    return {n, wi: interleave(readFloats(m*n), n), wh: interleave(readFloats(m*HIDDEN), HIDDEN),
            bi: readFloats(m), bh: readFloats(m)};
  }
  const model = {bottom: layer(BANDS), top: layer(HIDDEN),
                 weights: readFloats(classes*HIDDEN), bias: readFloats(classes)};
  if (name === 'whole') model.phrases = phrases.map(index);
  else {
    model.actors = actors.map(index);
    model.actions = actions.map(index);
  }
  return model;
}

const loaded = Promise.all(['mixed', 'balanced', 'whole', 'actions'].map(load));
loaded.then(() => self.postMessage({ready: true}), () => self.postMessage({error: true}));
self.onmessage = async ({data}) => {
  const {id, pcm} = data || {};
  try {
    const scores = recognize(await loaded, pcm);
    self.postMessage({id, scores}, [scores.buffer]);
  } catch (_) {
    self.postMessage({id, error: true});
  } finally {
    if (pcm instanceof Int16Array) pcm.fill(0);
  }
};
