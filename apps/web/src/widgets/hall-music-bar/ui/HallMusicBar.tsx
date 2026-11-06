import type { ChangeEvent } from "react";

import { useClockOffset } from "@/entities/connection";
import { soundCloudArtworkUrl, soundCloudLabels, soundCloudTrackUrl } from "@/shared/lib/soundcloud";
import { useTimelinePosition } from "@/shared/lib/playback";
import { SoundCloudCard } from "@/shared/ui/soundcloud";
import { HALL_CHANNEL, usePlayback, usePlaybackState } from "@/entities/playback";
import { useTranslation } from "@/shared/lib/i18n";

const now = () => Date.now();

/**
 * "♪ 1층 음악 · <제목>" (ruling R11, plan P9): a slim strip on top of the right panel while I'm on floor 1 outside the
 * rooms and the hall playlist plays, with mute and the volume (this browser only; default 30 %, P7 keeps both).
 */
export function HallMusicBar({ withMetadata = true }: { withMetadata?: boolean } = {}) {
  const { t } = useTranslation();
  const playback = usePlayback();
  const inHall = usePlaybackState((s) => s.channelId === HALL_CHANNEL);
  const sound = usePlaybackState(s => s.soundCloudMetadata);
  const song = usePlaybackState(s => s.state?.channelId === HALL_CHANNEL ? s.state.nowPlaying : null);
  const position = useTimelinePosition(withMetadata && song?.item.source === "SOUNDCLOUD" ? song : null, now, useClockOffset());
  const title = usePlaybackState((s) => (s.state?.channelId === HALL_CHANNEL ? (s.state.nowPlaying?.item.title ?? null) : null));
  const volume = usePlaybackState((s) => s.hallVolume);
  const muted = usePlaybackState((s) => s.hallMuted);
  if (playback === null || !inHall || title === null) return null;

  const onVolume = (event: ChangeEvent<HTMLInputElement>) => playback.setHallVolume(Number(event.target.value) / 100);

  return (
    <section
      aria-label={t("playback.hall.region")}
      className="flex flex-col gap-2 border-b border-border bg-surface px-3 py-1"
    >
      {withMetadata && song?.item.source === "SOUNDCLOUD" ? <>
        <SoundCloudCard {...soundCloudLabels(song.item.title, sound?.user?.username ?? song.item.addedBy.name)} artwork={song.item.thumbnailUrl ?? soundCloudArtworkUrl(sound)} url={soundCloudTrackUrl(song.item.sourceUrl ?? sound?.permalink_url, song.item.sourceRef)} />
        <progress aria-label={t("playback.nowPlaying.progress")} value={position} max={song.item.durationMs} className="song-progress h-1 w-full" />
      </> : null}
      <div className="flex items-center gap-2">
      <p className="min-w-0 flex-1 truncate text-xs text-text" title={title}>
        {t("playback.hall.label", { title })}
      </p>
      <button
        type="button"
        aria-pressed={muted}
        aria-label={t(muted ? "playback.hall.unmute" : "playback.hall.mute")}
        title={t(muted ? "playback.hall.unmute" : "playback.hall.mute")}
        onClick={() => playback.setHallMuted(!muted)}
        className={`flex min-h-10 min-w-10 shrink-0 items-center justify-center rounded-lg hover:bg-surface-raised ${
          muted ? "text-text-muted" : "text-text"
        }`}
      >
        <svg viewBox="0 0 20 20" className="size-5" fill="none" stroke="currentColor" strokeWidth={1.6} aria-hidden="true">
          <path d="M3 8v4h3l4 3V5L6 8H3z" fill="currentColor" />
          {muted ? <path d="M13 8l4 4M17 8l-4 4" /> : <path d="M13 7.5a3.5 3.5 0 010 5M15 5.5a6.5 6.5 0 010 9" />}
        </svg>
      </button>
      <input
        type="range"
        min={0}
        max={100}
        step={1}
        value={Math.round(volume * 100)}
        aria-label={t("playback.hall.volume")}
        onChange={onVolume}
        className="min-h-10 w-24 shrink-0 accent-primary"
      />
      </div>
    </section>
  );
}
