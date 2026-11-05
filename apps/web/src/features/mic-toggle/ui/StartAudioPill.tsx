import { useCanPlaybackAudio, useVoice } from "@/entities/voice";
import { audioUnlock, useAudioBlocked } from "@/shared/lib/audio";
import { useTranslation } from "@/shared/lib/i18n";

/**
 * "소리 켜기" over the map while the browser blocks playback (plan default): one press resumes it. One pill for voice
 * and M5 music: it shows while voice **or** the shared audio-unlock state (playback) is blocked, and the click resumes
 * the music first (synchronously, inside the gesture: AudioContext, SoundCloud `playVideo`), then voice.
 */
export function StartAudioPill() {
  const { t } = useTranslation();
  const voice = useVoice();
  const canPlay = useCanPlaybackAudio();
  const musicBlocked = useAudioBlocked();
  const voiceBlocked = voice !== null && !canPlay;
  if (!voiceBlocked && !musicBlocked) return null;
  return (
    <button
      type="button"
      onClick={() => {
        audioUnlock.unlock();
        if (voice !== null) void voice.startAudio();
      }}
      className="flex min-h-10 items-center gap-2 rounded-full border border-live bg-surface-raised px-4 text-sm font-semibold text-live shadow-lg hover:bg-surface"
    >
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true" className="size-4">
        <path d="M4 9v6h4l5 4V5L8 9H4zM16 9a4 4 0 0 1 0 6M19 6a8 8 0 0 1 0 12" />
      </svg>
      {t("voice.startAudio")}
    </button>
  );
}
