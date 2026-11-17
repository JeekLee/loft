/* global AudioWorkletProcessor, currentFrame, registerProcessor */
/* 48 kHz absolute-frame ring. Retain a short PCM history so signed anchor moves can re-place it. */
const CAPACITY = 1 << 18;
class PerformRing extends AudioWorkletProcessor {
  constructor() {
    super();
    this.samples = new Float32Array(CAPACITY);
    this.tags = new Float64Array(CAPACITY).fill(-1);
    this.history = [];
    this.until = currentFrame;
    this.stopped = false;
    this.playedAt = -Infinity;
    this.lastWave = new Float32Array(960);
    this.waveAt = 0;
    this.hole = 960;
    this.port.onmessage = ({ data }) => {
      if (data.type === "stop") { this.stopped = true; this.history = []; return; }
      if (this.stopped) return;
      if (data.type === "clear") { this.tags.fill(-1); this.history = []; this.lastWave.fill(0); this.hole = 960; return; }
      if (data.type === "move" && Number.isFinite(data.frames)) {
        this.tags.fill(-1);
        for (const chunk of this.history) { chunk.target += Math.round(data.frames); this.place(chunk); }
      }
      if (data.type === "chunk" && Number.isFinite(data.target) && data.pcm instanceof Float32Array && data.pcm.length <= 5760) {
        const chunk = { target: Math.round(data.target), pcm: data.pcm };
        const marginMs = (chunk.target - Math.max(this.until, currentFrame)) / 48;
        this.port.postMessage({ marginMs, chunks: Math.max(1, Math.round(chunk.pcm.length / 960)) });
        this.history = this.history.filter((c) => c.target + c.pcm.length > this.until - 96000);
        // Bound memory even if a malformed stamp, stalled context or large anchor jump arrives.
        if (chunk.target < this.until + CAPACITY && chunk.target + chunk.pcm.length > this.until - 96000) {
          this.history.push(chunk);
          if (this.history.length > 400) this.history.shift();
          this.place(chunk);
          const frames = Math.max(0, Math.min(chunk.pcm.length, chunk.target + chunk.pcm.length - Math.max(this.until, currentFrame)));
          if (frames) this.port.postMessage({ type: "scheduled", frames });
        }
      }
    };
  }
  place({ target, pcm }) {
    const from = Math.max(0, this.until - target, -target);
    const to = Math.min(pcm.length, this.until + CAPACITY - target);
    for (let i = from; i < to; i++) {
      const at = target + i, slot = at % CAPACITY;
      this.samples[slot] = pcm[i]; this.tags[slot] = at;
    }
  }
  process(_inputs, outputs) {
    if (this.stopped) return false;
    const out = outputs[0]?.[0];
    if (!out) return true;
    // Chromium can repeat currentFrame for several callbacks, then heal to the contiguous
    // frame. PCM still advances: reading the consumed slots again would emit concealment
    // and discard the queued voice when the label heals. Honour genuine forward skips.
    const frame = Math.max(currentFrame, this.until);
    let played = false;
    for (let i = 0; i < out.length; i++) {
      const at = frame + i, slot = at % CAPACITY;
      if (this.tags[slot] === at) {
        played = true; out[i] = this.samples[slot]; this.tags[slot] = -1;
        this.lastWave[this.waveAt++ % 960] = out[i]; this.hole = 0;
      } else {
        out[i] = this.hole < 960 ? this.lastWave[this.waveAt++ % 960] * (1 - this.hole++ / 960) : 0;
      }
    }
    if (played && frame - this.playedAt >= 960) {
      this.playedAt = frame; this.port.postMessage({ type: "played" });
    }
    this.until = frame + out.length;
    for (let c = 1; c < outputs[0].length; c++) outputs[0][c].set(out);
    return true;
  }
}
registerProcessor("loft-perform-ring", PerformRing);
