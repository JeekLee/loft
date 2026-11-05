// M3 voice (V6). The only slice that may import livekit-client (eslint `no-restricted-imports`). An entity, not a
// feature, so V7's features (mic button) and widgets (map ring, people tab) can all read it.
export { createBrowserVoice, type BrowserVoiceOptions, installVoiceDebugHook } from "./lib/browser-voice";
export { distanceGain, type GainRadii } from "./model/gain";
export type {
  AudioOutput,
  CreateVoiceRoom,
  InputDevice,
  InputDevices,
  MicPermissionResult,
  PositionSource,
  VoiceRoom,
  VoiceToken,
} from "./model/ports";
export { createVoiceSession, type Voice, type VoiceDebugView, type VoiceSessionOptions } from "./model/voice-session";
export type { MicState, VoiceParticipant, VoiceState, VoiceStatus } from "./model/voice-store";
export {
  type ParticipantMic,
  useCanPlaybackAudio,
  useInputDevices,
  useIsMuted,
  useMicState,
  useParticipantMic,
  useVoice,
  useVoiceState,
  useVoiceStatus,
  VoiceProvider,
} from "./ui/voice-context";

export { openMicrophoneStream } from "./lib/media-devices";
export type { EncodedAudioHooks } from "./model/encoded-audio";
export { type MicLease, type MicLeaseResult, type MicLeaseMode, MicLeaseRestoreError } from "./model/mic-leases";
