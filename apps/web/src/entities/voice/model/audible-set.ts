import type { VoiceAudibleSet } from "@loft/protocol";

/** The applied form of a `VoiceAudibleSet` (`voice.proto`): who I may hear and who may hear me (M6: independent sets). */
export type AudibleSet = {
  version: bigint;
  audible: ReadonlySet<string>;
  allowed: ReadonlySet<string>;
  /** Subset of `audible` heard at gain 1 (same studio, M4+). */
  sameRoom: ReadonlySet<string>;
  radii: { fullGainRadiusPx: number; enterRadiusPx: number; leaveRadiusPx: number };
};

export function toAudibleSet(message: VoiceAudibleSet): AudibleSet {
  const audible = new Set(message.audibleParticipantIds);
  return {
    version: message.version,
    audible,
    allowed: new Set(message.allowedListenerIds),
    sameRoom: new Set(message.sameRoomParticipantIds.filter((id) => audible.has(id))),
    radii: {
      fullGainRadiusPx: message.fullGainRadiusPx,
      enterRadiusPx: message.enterRadiusPx,
      leaveRadiusPx: message.leaveRadiusPx,
    },
  };
}

export type AudibleSetTracker = {
  /** The set to apply, or `null` when `version` is not newer than the last applied one (dropped). */
  accept(message: VoiceAudibleSet): AudibleSet | null;
  /** Back to 0: every new world connection, JoinWorld and floor change (`voice.proto` client rule). */
  reset(): void;
  lastApplied(): bigint;
};

/** Per-listener version rule of `VoiceAudibleSet`: the versions are world-wide and not consecutive, only increasing. */
export function createAudibleSetTracker(): AudibleSetTracker {
  let last = 0n;
  return {
    accept(message) {
      if (message.version <= last) return null;
      last = message.version;
      return toAudibleSet(message);
    },
    reset() {
      last = 0n;
    },
    lastApplied: () => last,
  };
}
