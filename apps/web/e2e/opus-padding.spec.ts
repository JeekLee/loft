import { expect, test } from "./hermetic-fixtures";

test("Opus stamps preserve WebCodecs PCM for packing codes 0/1/2/3", async ({ page }) => {
  // A blank same-origin page loads the production codec without starting the app or any server connection.
  await page.route("**/codec-probe", (route) => route.fulfill({ contentType: "text/html", body: "<html></html>" }));
  await page.goto("/codec-probe");
  // WebCodecs audio APIs are not yet in TypeScript lib.dom. Run this browser-only probe as JS.
  const result = await page.evaluate<{ cases: number; samples: number; maxDifference: number }>(`(async () => {
    const { stamp, read } = await import('/src/shared/lib/perform-audio/opus-padding.ts');
    const encoded = [];
    const encoder = new AudioEncoder({
      output(chunk) { const bytes = new Uint8Array(chunk.byteLength); chunk.copyTo(bytes); encoded.push(bytes); },
      error(error) { throw error; },
    });
    encoder.configure({ codec: 'opus', sampleRate: 48000, numberOfChannels: 1, bitrate: 64000 });
    const samples = new Float32Array(960 * 8);
    for (let i = 0; i < samples.length; i++) samples[i] = Math.sin(i * 2 * Math.PI * 440 / 48000) * 0.25;
    const data = new AudioData({ format: 'f32-planar', sampleRate: 48000, numberOfChannels: 1,
      numberOfFrames: samples.length, timestamp: 0, data: samples });
    encoder.encode(data); data.close(); await encoder.flush(); encoder.close();
    // Code 0 is the encoder's 20 ms packet. Use the same compressed frame twice for CBR cases;
    // two different-sized encoder frames exercise code 2 and code 3 VBR.
    const first = encoded.find(p => (p[0] & 3) === 0);
    if (!first) throw Error('expected code 0 Opus encoder output');
    const second = encoded.find(p => (p[0] & 252) === (first[0] & 252) && (p[0] & 3) === 0 && p.length !== first.length);
    if (!second) throw Error('expected variable-length Opus output');
    const toc = first[0] & 252, a = [...first.slice(1)], b = [...second.slice(1)];
    const size = a.length < 252 ? [a.length] : [252 + (a.length & 3), (a.length - 252 - (a.length & 3)) / 4];
    const packets = [first, new Uint8Array([toc | 1, ...a, ...a]),
      new Uint8Array([toc | 2, ...size, ...a, ...b]), new Uint8Array([toc | 3, 2, ...a, ...a]),
      new Uint8Array([toc | 3, 130, ...size, ...a, ...b]),
      new Uint8Array([toc | 3, 66, 0, ...a, ...a]),
      new Uint8Array([toc | 3, 66, 5, ...a, ...a, 0, 0, 0, 0, 0])];
    async function decode(packet) {
      const pcm = [];
      let failure;
      const decoder = new AudioDecoder({ output(data) {
        const out = new Float32Array(data.numberOfFrames);
        data.copyTo(out, { planeIndex: 0, format: 'f32-planar' }); pcm.push(...out); data.close();
      }, error(error) { failure = error; } });
      decoder.configure({ codec: 'opus', sampleRate: 48000, numberOfChannels: 1 });
      decoder.decode(new EncodedAudioChunk({ type: 'key', timestamp: 0, data: packet }));
      await decoder.flush(); decoder.close(); if (failure) throw failure; return pcm;
    }
    let count = 0, maxDifference = 0;
    for (const packet of packets) {
      const padded = stamp(packet, 0xffffffff);
      if (read(padded) !== 0xffffffff) throw Error('stamp lost');
      const original = await decode(packet), stamped = await decode(padded);
      if (!original.length || original.length !== stamped.length) throw Error('PCM length differs');
      for (let i = 0; i < original.length; i++) maxDifference = Math.max(maxDifference, Math.abs(original[i] - stamped[i]));
      count += original.length;
    }
    return { cases: packets.length, samples: count, maxDifference };
  })()`);
  expect(result.cases).toBe(7);
  expect(result.samples).toBeGreaterThan(0);
  expect(result.maxDifference).toBe(0);
});
