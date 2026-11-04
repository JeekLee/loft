/** The slice of the voice state the ring reads (`VoiceState` fits structurally; no voice import in the map). */
export type SpeakingState = {
  participants: Readonly<Record<string, { speaking: boolean; level: number }>>;
  subscribed: readonly string[];
};

export type SpeakingSource = {
  getState(): SpeakingState;
  subscribe(listener: (state: SpeakingState, previous: SpeakingState) => void): () => void;
};

/** How the `live` ring around an avatar's feet looks: `scale` 1 (quiet) .. `1 + RING_GROWTH`, `alpha` likewise. */
export type RingStyle = { scale: number; alpha: number };

const RING_GROWTH = 0.4;
const RING_ALPHA_MIN = 0.55;

export function ringStyle(p: { speaking: boolean; level: number }): RingStyle | null {
  if (!p.speaking) return null;
  const level = Math.min(Math.max(p.level, 0), 1);
  return { scale: 1 + RING_GROWTH * level, alpha: RING_ALPHA_MIN + (1 - RING_ALPHA_MIN) * level };
}

export type SpeakingRings = {
  /** The ring for `userId` now, or null (silent, or someone I do not hear). */
  ring(userId: string): RingStyle | null;
  dispose(): void;
};

/**
 * Speaking rings for the map (plan default, ruling R10): the scene asks every frame, the answers come from a
 * subscription to the voice store (levels change several times a second; nothing goes through React). Only me
 * and people I am subscribed to get a ring — the store already keeps `speaking` false for anyone else, this is
 * the same rule checked again where it is drawn.
 */
export function createSpeakingRings(source: SpeakingSource | null, selfUserId: () => string | null): SpeakingRings {
  let rings = new Map<string, RingStyle>();
  const rebuild = (state: SpeakingState) => {
    const next = new Map<string, RingStyle>();
    const self = selfUserId();
    for (const [id, p] of Object.entries(state.participants)) {
      if (id !== self && !state.subscribed.includes(id)) continue;
      const style = ringStyle(p);
      if (style) next.set(id, style);
    }
    rings = next;
  };
  if (source) rebuild(source.getState());
  const off =
    source?.subscribe((state, previous) => {
      if (state.participants !== previous.participants || state.subscribed !== previous.subscribed) rebuild(state);
    }) ?? (() => {});
  return {
    ring: (userId) => rings.get(userId) ?? null,
    dispose() {
      off();
      rings = new Map();
    },
  };
}
