export type Mp3Frame = { data: Uint8Array; sampleRate: number; samples: number; sample: number };
type Header = { version: number; sampleRate: number; samples: number; length: number; tagAt: number };
const SYNC_SEARCH = 64 * 1024;
const matches = (bytes: Uint8Array, at: number, text: string) =>
  [...text].every((letter, i) => bytes[at + i] === letter.charCodeAt(0));

function headerAt(bytes: Uint8Array, at: number): Header | null {
  if (at + 4 > bytes.length) return null;
  const b = bytes[at + 1]!;
  const c = bytes[at + 2]!;
  const version = b >> 3 & 3;
  const index = c >> 4;
  const rateIndex = c >> 2 & 3;
  if (bytes[at] !== 255 || (b & 224) !== 224 || (b & 6) !== 2 || version === 1 ||
      index === 0 || index === 15 || rateIndex === 3 || (bytes[at + 3]! & 3) === 2) return null;
  const sampleRate = [44100, 48000, 32000][rateIndex]! / (version === 3 ? 1 : version === 2 ? 2 : 4);
  const kbps = (version === 3 ? [0, 32, 40, 48, 56, 64, 80, 96, 112, 128, 160, 192, 224, 256, 320] :
    [0, 8, 16, 24, 32, 40, 48, 56, 64, 80, 96, 112, 128, 144, 160])[index]!;
  const mono = bytes[at + 3]! >> 6 === 3;
  return { version, sampleRate, samples: version === 3 ? 1152 : 576,
    length: Math.floor((version === 3 ? 144000 : 72000) * kbps / sampleRate) + (c >> 1 & 1),
    tagAt: 4 + ((b & 1) === 0 ? 2 : 0) + (version === 3 ? (mono ? 17 : 32) : (mono ? 9 : 17)) };
}
function skipTag(bytes: Uint8Array, at: number): number {
  if (!matches(bytes, at, "ID3")) return at;
  if (at + 10 > bytes.length) throw new Error("Truncated ID3 tag");
  let size = 0;
  for (let i = 6; i < 10; i++) {
    const value = bytes[at + i]!;
    if (value & 128) throw new Error("Invalid ID3 size");
    size = size * 128 + value;
  }
  const next = at + 10 + size + ((bytes[at + 5]! & 16) ? 10 : 0);
  if (next > bytes.length) throw new Error("Truncated ID3 tag");
  return next;
}
const sameStream = (a: Header, b: Header) => a.version === b.version && a.sampleRate === b.sampleRate;
function resync(bytes: Uint8Array, at: number, stream: Header | null): number {
  const end = Math.min(bytes.length - 4, at + SYNC_SEARCH);
  for (let candidate = at; candidate <= end; candidate++) {
    const header = headerAt(bytes, candidate);
    if (!header || (stream && !sameStream(header, stream))) continue;
    const next = candidate + header.length;
    const following = headerAt(bytes, next);
    if (next === bytes.length || (following && sameStream(header, following))) return candidate;
  }
  throw new Error("Unrecoverable MP3 span");
}

/** Same bounded header-pair resync as server MpegFrameScanner; never return a silent shortened success. */
export function splitMp3(bytes: Uint8Array): Mp3Frame[] {
  const frames: Mp3Frame[] = [];
  let at = 0;
  let sample = 0;
  let stream: Header | null = null;
  while (at < bytes.length) {
    const afterTag = skipTag(bytes, at);
    if (afterTag !== at) { at = afterTag; continue; }
    // ID3v1 and zero fill are legitimate trailing metadata, not a corrupt interior span.
    if ((bytes.length - at === 128 && matches(bytes, at, "TAG")) || bytes.subarray(at).every((b) => b === 0)) break;
    if (!stream) at = resync(bytes, at, null);
    const header = headerAt(bytes, at);
    if (!header || (stream && !sameStream(header, stream))) {
      at = resync(bytes, at + 1, stream);
      continue;
    }
    if (at + header.length > bytes.length) throw new Error("Truncated MP3 frame");
    stream ??= header;
    const data = bytes.subarray(at, at + header.length);
    const metadata = frames.length === 0 && ["Xing", "Info"].some((tag) => matches(data, header.tagAt, tag));
    if (!metadata) {
      frames.push({ data, sampleRate: header.sampleRate, samples: header.samples, sample });
      sample += header.samples;
    }
    at += header.length;
  }
  if (frames.length === 0) throw new Error("No MP3 audio frames");
  return frames;
}
