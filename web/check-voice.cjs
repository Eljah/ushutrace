// node web/check-voice.cjs web/target/site/voice [phrase-table.tsv]
// Optional TSV is the Java PhraseTable output with arguments "fused 26 0".
// Run from the same working directory as PhraseTable for relative WAV paths.
'use strict';

const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {join, resolve} = require('node:path');
const {performance} = require('node:perf_hooks');

const root = resolve(process.argv[2] || join(__dirname, 'src/main/site/voice'));
const location = new URL('https://example.invalid/ushutrace/voice/recognizer.js?v=test');
let requests = 0;
global.fetch = async (url, options) => {
  assert.equal(url.origin, location.origin);
  assert.equal(url.search, location.search);
  assert.equal(options.mode, 'same-origin');
  assert.match(url.pathname, /^\/ushutrace\/voice\/(mixed|whole|balanced)-128\.(bin|labels)$/);
  requests++;
  const file = readFileSync(join(root, url.pathname.split('/').pop()));
  return {ok: true, text: () => file.toString(),
          arrayBuffer: () => file.buffer.slice(file.byteOffset, file.byteOffset + file.length)};
};

let receive;
const ready = new Promise(done => { receive = done; });
global.self = {location, postMessage: data => receive(structuredClone(data))};
require(join(root, 'recognizer.js'));
let id = 0;
async function send(pcm) {
  const response = new Promise(done => { receive = done; });
  self.onmessage({data: {id: ++id, pcm}});
  const message = await response;
  assert.equal(message.id, id);
  if (pcm instanceof Int16Array) assert(pcm.every(x => x === 0));
  return message;
}

function wav(path) {
  const bytes = readFileSync(path);
  assert.equal(bytes.toString('ascii', 0, 4), 'RIFF');
  assert.equal(bytes.toString('ascii', 8, 12), 'WAVE');
  let valid = false;
  for (let i = 12; i + 8 <= bytes.length;) {
    const kind = bytes.toString('ascii', i, i + 4), n = bytes.readUInt32LE(i+4);
    i += 8;
    assert(i+n <= bytes.length);
    if (kind === 'fmt ') {
      valid = bytes.readUInt16LE(i) === 1 && bytes.readUInt16LE(i+2) === 1 &&
              bytes.readUInt32LE(i+4) === 16000 && bytes.readUInt16LE(i+14) === 16;
    }
    if (kind === 'data') {
      assert(valid && n%2 === 0);
      return Int16Array.from({length: n/2}, (_, j) => bytes.readInt16LE(i + 2*j));
    }
    i += n + n%2;
  }
  throw Error('Missing WAV payload');
}

function compare(scores, expected) {
  assert(scores instanceof Float64Array && scores.length === 26);
  assert.equal(expected.length, 26);
  const diff = Math.max(...scores.map((s, i) => Math.abs(s-expected[i])));
  assert(diff < 1e-3, 'Java score difference '+diff);
  const rank = a => Array.from(a.keys()).sort((i, j) => a[j]-a[i]).slice(0, 2);
  assert.deepEqual(rank(scores), rank(expected));
  return diff;
}

async function check() {
  assert((await ready).ready, 'Cannot load local GRU weights and labels');
  assert.equal(requests, 6);
  assert((await send('invalid')).error);
  assert((await send(new Int16Array(16000))).scores.every(s => s === -1e9));

  // Deterministic PCM16 with a leading gap and an interior pause.
  // Reference values from voice-lab out/ildar, all 26 normalized fused scores.
  const probe = Int16Array.from({length: 20771}, (_, i) =>
    (i >= 1100 && i < 9513) || (i >= 11277 && i < 17543)
      ? (i*173%289-144)*(19+Math.floor(i/1003)) : 0);
  compare((await send(probe)).scores, [
    -13.197527, -13.060415, -21.610883, -21.248272, -19.962598, -20.174063,
    -20.867894, -21.061666, -23.450630, -22.249908, -17.400603, -18.349592,
    -20.257969, -21.247438, -19.642346, -18.895878, -14.390448, -12.475454,
    -14.774326, -16.015690, -18.617700, -18.182498, -17.687070, -15.741374,
    -20.334160, -20.052280
  ]);
  console.log('Worker ready, malformed input, silence and Java probe OK');

  if (process.argv[3]) {
    const times = [];
    let maxDiff = 0;
    for (const record of readFileSync(process.argv[3], 'utf8').trim().split(/\r?\n/)) {
      const row = record.split('\t');
      const pcm = wav(row[0]), time = performance.now();
      const {scores} = await send(pcm);
      times.push(performance.now()-time);
      maxDiff = Math.max(maxDiff, compare(scores, row.slice(5).map(Number)));
    }
    times.sort((a,b) => a-b);
    const ms = q => times[Math.floor(q*times.length)].toFixed(1);
    console.log(times.length+' WAV, Java top two match, max score error '+maxDiff+
                ', median '+ms(.5)+' ms, p95 '+ms(.95)+' ms');
  }
  assert.equal(requests, 6, 'Unexpected request during inference');
}

check().catch(e => { console.error(e); process.exitCode = 1; });
