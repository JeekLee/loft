import { useIsBlocked } from "@/entities/block";
import { type ParticipantMic, useParticipantMic } from "@/entities/voice";
import { MicIcon } from "@/features/mic-toggle";
import { useTranslation } from "@/shared/lib/i18n";

const micTone: Record<ParticipantMic, string> = {
  off: "text-text-muted",
  on: "text-text",
  speaking: "rounded-full bg-live/15 text-live ring-1 ring-live",
};

/** The row's mic (꺼짐 / 켜짐 / 말하는 중; nobody in LiveKit = 꺼짐; speaking only for people I hear, R10). */
export function PersonMic({ userId }: { userId: string }) {
  const { t } = useTranslation();
  const mic = useParticipantMic(userId);
  return (
    <span
      role="img"
      aria-label={t(`world.people.mic.${mic}`)}
      title={t(`world.people.mic.${mic}`)}
      data-mic={mic}
      className={`flex size-6 shrink-0 items-center justify-center ${micTone[mic]}`}
    >
      <MicIcon crossed={mic === "off"} className="size-4" />
    </span>
  );
}

/** "차단됨" next to the name of someone I block (they stay listed and visible, ruling R8). */
export function BlockedBadge({ userId }: { userId: string }) {
  const { t } = useTranslation();
  if (!useIsBlocked(userId)) return null;
  return (
    <span className="shrink-0 rounded border border-danger px-1.5 py-0.5 text-xs text-danger">{t("world.people.blocked")}</span>
  );
}
