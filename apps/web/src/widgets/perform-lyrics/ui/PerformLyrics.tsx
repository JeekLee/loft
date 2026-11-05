import { useQuery } from "@tanstack/react-query";
import { useCallback, useEffect, useMemo, useState } from "react";

import { useClockOffset } from "@/entities/connection";
import { usePerform, usePerformState } from "@/entities/perform";
import { playbackMediaQueryOptions, usePlaybackState } from "@/entities/playback";
import { useWorldState } from "@/entities/world";
import { features } from "@/shared/config/features";
import { useTranslation } from "@/shared/lib/i18n";
import { currentLineIndex, parseLrc } from "@/shared/lib/lrc";

const systemNow = () => Date.now();

export function PerformLyrics({ now = systemNow }: { now?: () => number }) {
  const stage = usePerformState((s) => s.active);
  const self = useWorldState((s) => s.selfUserId);
  if (!features.perform || !stage || stage.performerUserId !== self) return null;
  return <Lyrics key={stage.itemId} now={now} />;
}

function Lyrics({ now }: { now: () => number }) {
  const { t } = useTranslation();
  const perform = usePerform();
  const stage = usePerformState((s) => s.active)!;
  const playing = usePlaybackState((s) => s.state?.nowPlaying);
  const people = useWorldState((s) => s.people);
  const offset = useClockOffset();
  const serverNow = useCallback(() => now() + (offset ?? 0), [now, offset]);
  const media = useQuery(playbackMediaQueryOptions(stage.itemId, serverNow));
  const lines = useMemo(() => parseLrc(media.data?.lyrics ?? ""), [media.data?.lyrics]);
  const [tick, setTick] = useState(serverNow);
  useEffect(() => {
    const timer = setInterval(() => setTick(serverNow()), 100);
    return () => clearInterval(timer);
  }, [serverNow]);
  // Performer hears D=0. Countdown also uses unclamped server song position before the first LRC line.
  const position = tick - (playing?.startedAtServerMs ?? tick);
  const index = currentLineIndex(lines, position);
  const remaining = (lines[0]?.timeMs ?? 0) - position;
  const countdown = index < 0 && remaining > 0 && remaining <= 3000 ? Math.ceil(remaining / 1000) : null;
  const next = lines.slice(index + 1, index + 3);
  return (
    <section
      aria-label={t("perform.lyrics.region")}
      className="pointer-events-auto w-full rounded-lg border border-border bg-surface/95 p-4 text-center shadow-lg"
    >
      <p className="min-h-10 text-2xl font-semibold text-text" aria-live="off">
        {countdown !== null
          ? t("perform.lyrics.countdown", { count: countdown })
          : (lines[index]?.text ?? t("perform.lyrics.ready"))}
      </p>
      {next.map((line, i) => (
        <p key={`${line.timeMs}:${i}`} className="truncate text-sm text-text-muted">
          {line.text}
        </p>
      ))}
      <label className="flex min-h-10 items-center justify-center gap-2 text-sm text-text">
        <input
          type="checkbox"
          role="switch"
          checked={stage.talkbackEnabled}
          onChange={(event) => perform?.setTalkbackEnabled(event.target.checked)}
          className="size-4 accent-primary"
        />
        {t("perform.talkback.receive")}
      </label>
      <p role="status" className="text-sm text-live">
        {stage.talkbackEnabled
          ? stage.talkbackUserIds
              .map((id) =>
                t("perform.talkback.holder", {
                  name: people[id]?.name ?? t("perform.talkback.someone"),
                }),
              )
              .join(" · ")
          : null}
      </p>
    </section>
  );
}

export function PerformTurnNotice() {
  const { t } = useTranslation();
  const perform = usePerform();
  const item = usePerformState((s) => s.turnItemId);
  if (!features.perform || !item) return null;
  return (
    <div
      role="status"
      className="flex max-w-xl items-center gap-2 rounded-lg border border-primary bg-surface p-3 text-sm text-text"
    >
      <p>{t("perform.turn")}</p>
      <button
        type="button"
        onClick={() => perform?.store.setState({ turnItemId: null })}
        aria-label={t("perform.dismiss")}
        className="min-h-10 px-3 text-text-muted"
      >
        {t("perform.dismiss")}
      </button>
    </div>
  );
}
