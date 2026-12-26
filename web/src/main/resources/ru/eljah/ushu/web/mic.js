// One-way capture. No signal is written to the output channels.
class PcmCapture extends AudioWorkletProcessor {
  constructor() {
    super();
    this.pcm = new Int16Array(320);
    this.pos = this.phase = this.sum = this.samples = 0;
  }
  process(inputs) {
    const mono = inputs[0][0];
    if (!mono) return true;
    for (const x of mono) {
      this.sum += x;
      this.samples++;
      this.phase += 16000;
      if (this.phase >= sampleRate) {
        const sample = Math.round(32767 * this.sum / this.samples);
        this.pcm[this.pos++] = Math.max(-32768, Math.min(32767, sample));
        if (this.pos === this.pcm.length) {
          this.port.postMessage(this.pcm);
          this.pos = 0;
        }
        this.phase -= sampleRate;
        this.sum = this.samples = 0;
      }
    }
    return true;
  }
}
registerProcessor('ushu-pcm', PcmCapture);
