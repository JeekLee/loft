/** RFC 6716 §3.2: framing only, never changes compressed frame bytes. */
type Packet = { toc: number; frames: Uint8Array[]; padding: Uint8Array };
const invalid = (): never => { throw new RangeError("PRF-Opus: invalid packet framing"); };

function parse(payload: Uint8Array): Packet {
  if (payload.length === 0) return invalid();
  const toc = payload[0]!;
  let cursor = 1;
  let end = payload.length;
  const byte = () => cursor < end ? payload[cursor++]! : invalid();
  const length = () => {
    const first = byte();
    return first < 252 ? first : first + 4 * byte();
  };
  const code = toc & 3;
  let count = code === 0 ? 1 : 2;
  let vbr = code === 2;
  let padding = payload.subarray(end);
  if (code === 3) {
    const control = byte();
    count = control & 63;
    vbr = (control & 128) !== 0;
    if (control & 64) {
      let size = 0;
      let value: number;
      do {
        value = byte();
        size += value === 255 ? 254 : value;
      } while (value === 255);
      end -= size;
      if (cursor > end) return invalid();
      padding = payload.subarray(end);
    }
  }
  const config = toc >>> 3;
  const duration = config >= 16 ? 2.5 * (1 << (config & 3))
    : config >= 12 ? 10 * (1 << (config & 1)) : [10, 20, 40, 60][config & 3]!;
  if (count === 0 || count > 48 || count * duration > 120) return invalid();
  const sizes: number[] = [];
  if (vbr) {
    for (let i = 0; i < count - 1; i++) sizes.push(length());
    sizes.push(end - cursor - sizes.reduce((sum, size) => sum + size, 0));
  } else {
    const size = (end - cursor) / count;
    if (!Number.isInteger(size)) return invalid();
    for (let i = 0; i < count; i++) sizes.push(size);
  }
  const frames = sizes.map((size) => {
    if (size < 0 || size > 1275 || cursor + size > end) return invalid();
    const frame = payload.subarray(cursor, cursor + size);
    cursor += size;
    return frame;
  });
  if (cursor !== end) return invalid();
  return { toc, frames, padding };
}

/**
 * Code 3 padding carries 'S' + uint32 BE song position (48 kHz samples).
 * Padding data intentionally violates the encoder's zero-fill MUST; decoders MUST accept it (S1 A-C1).
 * Existing padding is replaced; repeated stamping does not grow a packet. The 1275 limit is per frame.
 */
export function stamp(payload: Uint8Array, songSample: number): Uint8Array {
  if (!Number.isInteger(songSample) || songSample < 0 || songSample > 0xffffffff) {
    throw new RangeError("PRF-Opus: song sample must be uint32");
  }
  const { toc, frames } = parse(payload);
  const vbr = frames.some((frame) => frame.length !== frames[0]!.length);
  const header = [(toc & 252) | 3, (vbr ? 128 : 0) | 64 | frames.length, 5];
  if (vbr) {
    for (const frame of frames.slice(0, -1)) {
      const size = frame.length;
      if (size < 252) header.push(size);
      else {
        const first = 252 + (size & 3);
        header.push(first, (size - first) / 4);
      }
    }
  }
  const result = new Uint8Array(header.length + frames.reduce((sum, frame) => sum + frame.length, 0) + 5);
  result.set(header);
  let cursor = header.length;
  for (const frame of frames) {
    result.set(frame, cursor);
    cursor += frame.length;
  }
  result[cursor] = 0x53;
  new DataView(result.buffer).setUint32(cursor + 1, songSample, false);
  return result;
}

/** Missing/stripped trailers and malformed packets are ignored by the perform receiver. */
export function read(payload: Uint8Array): number | null {
  try {
    const { padding } = parse(payload);
    if (padding.length < 5 || padding[padding.length - 5] !== 0x53) return null;
    return new DataView(padding.buffer, padding.byteOffset, padding.byteLength).getUint32(padding.length - 4, false);
  } catch {
    return null;
  }
}
