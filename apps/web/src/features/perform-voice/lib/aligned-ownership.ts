import type { ListenerAlignment } from "@/entities/perform";

/** Only worklet-confirmed future PCM counts; decoder output alone may already be late. */
export function createAlignedOwnership(now: () => number, gain: (aligned: boolean) => void,
  event: (name: "perform_align_starved" | "perform_align_resumed") => void,
  onAlignment?: (status: ListenerAlignment) => void) {
  let active = false, starved = false, draining = false, audible = true;
  let lastUsable = now(), lastPlayed = now(), lastActivation = -Infinity, continuity = -Infinity, continuousStart = now(), samples = 0;
  let startup = now(), status: ListenerAlignment = "pending";
  const alignment = (next: ListenerAlignment) => {
    if (next === status) return;
    status = next; onAlignment?.(next);
  };
  const reset = () => { samples = 0; continuity = -Infinity; continuousStart = now(); };
  const release = () => { if (active) { active = false; gain(false); } reset(); };
  return {
    scheduled(frames: number) {
      if (!audible || draining || frames <= 0) return;
      const time = now();
      if (time - continuity > 100) reset();
      continuity = time; lastUsable = time; samples += frames;
    },
    played() {
      lastPlayed = now();
      if (active || !audible || draining) return;
      const time = now();
      // 200ms rejects isolated bursts at startup; recovery requires 500ms of
      // continuous usable PCM and a five-second interval between crossovers.
      if (time - continuity > 100 || samples < (starved ? 24000 : 9600) || (starved && time - continuousStart < 500) || time - lastActivation < 5000) return;
      active = true; lastActivation = time; gain(true); alignment("aligned");
      if (starved) event("perform_align_resumed");
      starved = false;
    },
    tick() {
      if (!draining && audible && status === "pending" && now() - startup >= 3000) alignment("fallback");
      if (draining || !audible || starved || now() - Math.min(lastUsable, active ? lastPlayed : lastUsable) < 1000) return;
      if (active) alignment("fallback");
      starved = true; release(); event("perform_align_starved");
    },
    audible(value: boolean) {
      if (value === audible) return;
      audible = value; release(); lastUsable = now();
      startup = now(); alignment("pending");
    },
    drain() { draining = true; alignment("pending"); },
  };
}
