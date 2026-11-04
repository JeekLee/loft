import { createContext, type ReactNode, useContext } from "react";
import { useStore } from "zustand";
import { useShallow } from "zustand/react/shallow";

import type { Voice } from "../model/voice-session";
import { createVoiceStore, type MicState, type VoiceState, type VoiceStatus } from "../model/voice-store";

const VoiceContext = createContext<Voice | null>(null);

/** Inert state for readers outside a voice session (feature flag off): mic off, nobody speaking. */
const inertStore = createVoiceStore();

/** Provides the voice session the composition root created (`null` when `features.voice` is off). */
export function VoiceProvider({ voice, children }: { voice: Voice | null; children: ReactNode }) {
  return <VoiceContext.Provider value={voice}>{children}</VoiceContext.Provider>;
}

/**
 * The voice controller (`enableMic`, `disableMic`, `selectInputDevice`, `setMuted`, `startAudio`, and `store` for
 * non-React readers such as the map's speaking ring), or `null` when voice is off.
 */
export function useVoice(): Voice | null {
  return useContext(VoiceContext);
}

/**
 * Selects from the voice state (the inert default when voice is off). `participants[*].level` changes several
 * times a second: React components should not select levels; the map subscribes to `useVoice()?.store` directly.
 */
export function useVoiceState<T>(selector: (state: VoiceState) => T): T {
  return useStore(useVoice()?.store ?? inertStore, selector);
}

export const useVoiceStatus = (): VoiceStatus => useVoiceState((s) => s.status);
export const useMicState = (): MicState => useVoiceState((s) => s.mic);
export const useCanPlaybackAudio = (): boolean => useVoiceState((s) => s.canPlaybackAudio);
export const useInputDevices = () =>
  useVoiceState(useShallow((s) => ({ devices: s.inputDevices, selectedId: s.selectedInputId })));
export const useIsMuted = (identity: string): boolean => useVoiceState((s) => s.muted[identity] === true);

/** People-tab mic icon (plan: 꺼짐 / 켜짐 / 말하는 중). Speaking only for people I hear and me (R10). */
export type ParticipantMic = "off" | "on" | "speaking";
export const useParticipantMic = (identity: string): ParticipantMic =>
  useVoiceState((s) => {
    const p = s.participants[identity];
    if (!p) return "off";
    if (p.speaking) return "speaking";
    return p.micOn ? "on" : "off";
  });
