import { useCanPlaybackAudio, useVoice } from "@/entities/voice";
import { useTranslation } from "@/shared/lib/i18n";

/** "소리 켜기" over the map while the browser blocks playback (plan default): one press resumes it. */
export function StartAudioPill() {
  const { t } = useTranslation();
  const voice = useVoice();
  const canPlay = useCanPlaybackAudio();
  if (voice === null || canPlay) return null;
  return (
    <button
      type="button"
      onClick={() => void voice.startAudio()}
      className="flex min-h-10 items-center gap-2 rounded-full border border-live bg-surface-raised px-4 text-sm font-semibold text-live shadow-lg hover:bg-surface"
    >
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true" className="size-4">
        <path d="M4 9v6h4l5 4V5L8 9H4zM16 9a4 4 0 0 1 0 6M19 6a8 8 0 0 1 0 12" />
      </svg>
      {t("voice.startAudio")}
    </button>
  );
}
