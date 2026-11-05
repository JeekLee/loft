export type Mp3Frame = { data: Uint8Array; sampleRate: number; samples: number; sample: number };

/** MPEG Layer III frames, excluding ID3 and Xing/Info metadata frames (not audio). */
export function splitMp3(bytes: Uint8Array): Mp3Frame[] {
  const frames: Mp3Frame[] = [];
  let at = 0;
  let sample = 0;
  if (String.fromCharCode(...bytes.subarray(0, 3)) === "ID3") {
    at = 10 + ((bytes[6]! & 127) << 21 | (bytes[7]! & 127) << 14 | (bytes[8]! & 127) << 7 | bytes[9]! & 127);
    if (bytes[5]! & 16) at += 10;
  }
  while (at + 4 <= bytes.length) {
    const b = bytes[at + 1]!;
    const c = bytes[at + 2]!;
    if (bytes[at] !== 255 || (b & 224) !== 224 || (b & 6) !== 2 || (b & 24) === 8) break;
    const version = b >> 3 & 3;
    const index = c >> 4;
    const rateIndex = c >> 2 & 3;
    if (index === 0 || index === 15 || rateIndex === 3) throw new Error("Unsupported MP3 header");
    const sampleRate = [44100, 48000, 32000][rateIndex]! / (version === 3 ? 1 : version === 2 ? 2 : 4);
    const kbps = (version === 3 ? [0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320] :
      [0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160])[index]!;
    const length = Math.floor((version === 3 ? 144000 : 72000) * kbps / sampleRate) + (c >> 1 & 1);
    if (at + length > bytes.length) throw new Error("Truncated MP3 frame");
    const data = bytes.subarray(at, at + length);
    const mono = (bytes[at + 3]! >> 6) === 3;
    const tagAt = 4 + ((b & 1) === 0 ? 2 : 0) + (version === 3 ? (mono ? 17 : 32) : (mono ? 9 : 17));
    const tag = String.fromCharCode(...data.subarray(tagAt, tagAt + 4));
    const samples = version === 3 ? 1152 : 576;
    if (!(frames.length === 0 && (tag === "Xing" || tag === "Info"))) {
      frames.push({ data, sampleRate, samples, sample });
      sample += samples;
    }
    at += length;
  }
  if (frames.length === 0) throw new Error("No MP3 audio frames");
  return frames;
}
