export type Packet = { rtp: number; sample: number; duration: number; data: Uint8Array<ArrayBuffer> };

/** Stateful Opus must be decoded in RTP order; waiting never changes a stamped song position. */
export function createReorderQueue(emit: (packet: Packet) => void, dropped: () => void = () => {}) {
  const pending = new Map<number, { packet: Packet; at: number }>();
  const seen = new Set<number>();
  let expected: number | null = null, firstAt: number | null = null, latest = -Infinity, wait = 40;
  let started = false;
  const pump = (now: number) => {
    if (firstAt === null || now - firstAt < 40) return;
    for (let count = 0; count < 128 && pending.size; count++) {
      const next = Math.min(...pending.keys());
      const entry = pending.get(next)!;
      if (expected !== null && next > expected && now - entry.at < wait) return;
      pending.delete(next);
      if (expected !== null && next < expected) { dropped(); continue; }
      started = true;
      expected = next + entry.packet.duration;
      emit(entry.packet);
    }
  };
  return {
    push(packet: Packet, now: number) {
      if (seen.has(packet.rtp)) { dropped(); return; }
      seen.add(packet.rtp); if (seen.size > 256) seen.delete(seen.values().next().value!);
      if (packet.rtp < latest) wait = Math.min(120, Math.max(wait, (latest - packet.rtp) / 48 + 20));
      if (started && expected !== null && packet.rtp < expected) { dropped(); return; }
      latest = Math.max(latest, packet.rtp);
      firstAt ??= now;
      // Invalid/wildly discontinuous timestamps cannot grow an unbounded decode backlog.
      if (pending.size >= 128) { pending.delete(Math.min(...pending.keys())); dropped(); }
      pending.set(packet.rtp, { packet, at: now });
    },
    pump,
    waitMs: () => wait,
    clear() { pending.forEach(() => dropped()); pending.clear(); seen.clear(); expected = null; firstAt = null; latest = -Infinity; wait = 40; started = false; },
  };
}

export type MarginStats = { chunks: number; lateChunks: number; minMarginMs: number; p01MarginMs: number };
/** Bounded integer-ms histogram; suspended main-thread timers cannot accumulate unbounded arrays. */
export function createMarginWindow(startMs: number) {
  const histogram = new Map<number, number>();
  let chunks = 0, lateChunks = 0, min = Infinity, lastReport = -Infinity, nextPeriodic = startMs + 5000;
  const stats = (): MarginStats => {
    const rank = Math.max(1, Math.ceil(chunks * 0.01));
    let n = 0, p01 = 0;
    for (const [margin, count] of [...histogram].sort(([a], [b]) => a - b)) {
      n += count; p01 = margin; if (n >= rank) break;
    }
    return { chunks, lateChunks, minMarginMs: chunks ? min : 0, p01MarginMs: p01 };
  };
  return {
    add(marginMs: number, count = 1) {
      if (!Number.isFinite(marginMs)) return;
      const value = Math.max(-10000, Math.min(10000, Math.floor(marginMs)));
      histogram.set(value, (histogram.get(value) ?? 0) + count);
      chunks += count; if (marginMs < 0) lateChunks += count;
      min = Math.min(min, value);
    },
    stats,
    poll(nowMs: number): MarginStats | null {
      if (!chunks || nowMs - lastReport < 4000) return null;
      const value = stats();
      if (nowMs < nextPeriodic && value.lateChunks === 0 && value.p01MarginMs >= 120) return null;
      histogram.clear(); chunks = 0; lateChunks = 0; min = Infinity; lastReport = nowMs; nextPeriodic = nowMs + 5000;
      return value;
    },
  };
}
