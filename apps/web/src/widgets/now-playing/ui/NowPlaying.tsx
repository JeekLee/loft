import { useMutation, useQuery } from "@tanstack/react-query";
import { type ChangeEvent, type ReactNode, useCallback, useEffect, useLayoutEffect, useState } from "react";

import { useClockOffset } from "@/entities/connection";
import { PerformStatus } from "@/entities/perform";
import {
  canModifyItem,
  type NowPlaying as NowPlayingState,
  PerformBadge,
  type PlaybackItem,
  playbackErrorKey,
  playbackMediaQueryOptions,
  type PlaybackErrorKey,
  usePlayback,
  usePlaybackState,
} from "@/entities/playback";
import { useViewer } from "@/entities/viewer";
import { useWorldState } from "@/entities/world";
import { queueApi } from "@/shared/api/playback";
import { useTranslation } from "@/shared/lib/i18n";
import { formatSongTime } from "@/shared/lib/playback";

import { useSongPosition } from "../model/use-song-position";
import { BarVisualizer } from "./BarVisualizer";
import { LpArt } from "./LpArt";
import { LrcLyrics, TextLyrics } from "./Lyrics";

const systemNow = () => Date.now();

/**
 * 지금 재생, the top of the right panel inside a studio (plan P8, "사용자에게 보이는 기본값"): YouTube in a visible
 * 16:9 player (≥ 200 px high, the engine renders into it via `mountVideo`); an mp3 as its cover (or the LP art) with
 * LRC lyrics (current line highlighted), text lyrics (slow scroll) or a bar visualizer. Under it the title, who added
 * it, the progress `m:ss / m:ss`, 건너뛰기 (only with the right, ruling R15) and the volume (this browser, 80 %).
 * `now` is injectable for tests; positions follow the server timeline, not the player.
 */
export function NowPlaying({ now = systemNow, hall = false, media }: { now?: () => number; hall?: boolean; media?: ReactNode }) {
  const { t } = useTranslation();
  const nowPlaying = usePlaybackState((s) => s.presentedNowPlaying);
  const player = usePlaybackState((s) => s.player);

  return (
    <section aria-label={t("playback.nowPlaying.region")} className="flex flex-col gap-3 border-b border-border p-3">
      {nowPlaying === null ? (
        media ?? <div className="flex items-center gap-3">
          <LpArt spinning={false} className="size-16 shrink-0 opacity-60" />
          <p className="text-sm text-text-muted">{t("playback.nowPlaying.empty")}</p>
        </div>
      ) : (
        <Playing media={media} hall={hall} key={`${nowPlaying.item.itemId}@${nowPlaying.startedAtServerMs}`} nowPlaying={nowPlaying} player={player} now={now} />
      )}
    </section>
  );
}

function Playing({ nowPlaying, player, now, hall, media }: { media?: ReactNode; nowPlaying: NowPlayingState; player: string; now: () => number; hall: boolean }) {
  const { t } = useTranslation();
  const { item } = nowPlaying;
  const position = useSongPosition(nowPlaying, now);
  const status =
    player === "snippet" ? t("playback.soundcloud.snippet") : player === "unplayable" ? t("playback.nowPlaying.unplayable") : player === "waiting" ? t("playback.nowPlaying.waiting") : null;

  return (
    <>
      <div className="relative">
        {media ?? (item.source === "SOUNDCLOUD" ? <SoundCloudStage item={item} /> : item.source === "YOUTUBE" ? <VideoStage item={item} /> : <UploadStage item={item} position={position} playing={player === "playing"} now={now} />)}
        {status !== null ? (
          <p
            role="status"
            className="mt-2 rounded-lg bg-bg px-3 py-2 text-center text-sm text-text"
          >
            {status}
          </p>
        ) : null}
      </div>
      <div className="flex min-w-0 flex-col gap-0.5">
        <div className="flex min-w-0 items-center gap-2">
          <p className="truncate font-semibold text-text" title={item.title}>
            {item.title}
          </p>
          {item.perform ? <PerformBadge /> : null}
        </div>
        {item.perform ? <PerformStatus itemId={item.itemId} name={item.addedBy.name} /> : null}
        {!hall ? <p className="truncate text-xs text-text-muted">{t("playback.nowPlaying.addedBy", { name: item.addedBy.name })}</p> : null}
      </div>
      <div className="flex flex-col gap-1">
        <progress
          aria-label={t("playback.nowPlaying.progress")}
          value={position}
          max={item.durationMs}
          className="song-progress h-1 w-full"
        />
        <p className="text-xs tabular-nums text-text-muted">
          {t("playback.nowPlaying.progressValue", {
            position: formatSongTime(position),
            duration: formatSongTime(item.durationMs),
          })}
        </p>
      </div>
      {!hall ? <Controls nowPlaying={nowPlaying} /> : null}
    </>
  );
}

function SoundCloudStage({ item }: { item: PlaybackItem }) {
  const { t } = useTranslation();
  const playback = usePlayback();
  const [element, setElement] = useState<HTMLDivElement | null>(null);
  useLayoutEffect(() => {
    if (!element || !playback) return;
    playback.mountSoundCloud(element);
    return () => playback.mountSoundCloud(null);
  }, [element, playback]);
  return <div className="flex flex-col gap-2">
    <div className="relative overflow-hidden rounded-lg bg-bg">
      <div ref={setElement} role="region" aria-label={t("playback.soundcloud.player", { title: item.title })} />
      <div aria-hidden="true" data-testid="soundcloud-shield" className="absolute inset-0 z-10" />
    </div>
    {item.sourceUrl ? <a href={item.sourceUrl} target="_blank" rel="noopener noreferrer"
      className="min-h-12 break-words text-sm text-primary underline underline-offset-4 focus-visible:outline focus-visible:outline-primary">
      {t("playback.soundcloud.credit", { title: item.title })}
    </a> : null}
  </div>;
}

/** The YouTube player's visible container: handed to the engine while mounted, released on unmount. */
function VideoStage({ item }: { item: PlaybackItem }) {
  const { t } = useTranslation();
  const playback = usePlayback();
  const [element, setElement] = useState<HTMLDivElement | null>(null);

  useEffect(() => {
    if (element === null || playback === null) return;
    playback.mountVideo(element);
    return () => playback.mountVideo(null);
  }, [element, playback]);

  return (
    <div
      ref={setElement}
      role="region"
      aria-label={t("playback.nowPlaying.video", { title: item.title })}
      className="aspect-video min-h-video w-full overflow-hidden rounded-lg bg-bg"
    />
  );
}

/** An mp3: cover (or LP art) beside its lyrics or the visualizer. Cover and lyrics come from `GET …/media`. */
function UploadStage({
  item,
  position,
  playing,
  now,
}: {
  item: PlaybackItem;
  position: number;
  playing: boolean;
  now: () => number;
}) {
  const { t } = useTranslation();
  const playback = usePlayback();
  const wantsMedia = item.hasCover || item.lyrics !== "NONE";
  // The engine already asked for this item's media (audio URL): the shared cache answers (review M4). Freshness is
  // judged on the server clock, like the engine's (re-review N1).
  const offset = useClockOffset();
  const serverNow = useCallback(() => now() + (offset ?? 0), [now, offset]);
  const media = useQuery({ ...playbackMediaQueryOptions(item.itemId, serverNow), enabled: wantsMedia });
  const coverUrl = media.data?.coverUrl ?? null;
  const lyrics = media.data?.lyrics ?? null;
  const kind = media.data?.lyricsKind ?? "NONE";

  return (
    <div className="flex gap-3">
      {coverUrl !== null ? (
        <img
          src={coverUrl}
          alt={t("playback.nowPlaying.cover", { title: item.title })}
          className="size-24 shrink-0 rounded-lg object-cover"
        />
      ) : (
        <LpArt spinning={playing} className="size-24 shrink-0" />
      )}
      <div className="flex min-w-0 flex-1 items-end">
        {lyrics !== null && kind === "LRC" ? (
          <LrcLyrics text={lyrics} positionMs={position} />
        ) : lyrics !== null && kind === "TEXT" ? (
          <TextLyrics text={lyrics} positionMs={position} durationMs={item.durationMs} />
        ) : (
          <BarVisualizer analyser={playback?.analyser() ?? null} playing={playing} />
        )}
      </div>
    </div>
  );
}

/** 건너뛰기 (the same right as delete, ruling R15) and the local volume. */
function Controls({ nowPlaying }: { nowPlaying: NowPlayingState }) {
  const { t } = useTranslation();
  const playback = usePlayback();
  const volume = usePlaybackState((s) => s.volume);
  const studio = useWorldState((s) => s.studio);
  const { data: viewer } = useViewer();
  const [problem, setProblem] = useState<PlaybackErrorKey | null>(null);
  const { item } = nowPlaying;
  const canSkip =
    studio !== null && canModifyItem(studio, { userId: viewer?.id ?? null, isAdmin: viewer?.role === "ADMIN" }, item);
  const skip = useMutation({
    mutationFn: () => queueApi.skip(studio!.studioId, item.itemId),
    onMutate: () => setProblem(null),
    onError: (error) => setProblem(playbackErrorKey(error)),
  });

  const onVolume = (event: ChangeEvent<HTMLInputElement>) => playback?.setVolume(Number(event.target.value) / 100);

  return (
    <div className="flex flex-col gap-2">
      <div className="flex items-center gap-3">
        <label className="flex min-h-10 min-w-0 flex-1 items-center gap-2 text-xs text-text-muted">
          <span className="shrink-0">{t("playback.nowPlaying.volume")}</span>
          <input
            type="range"
            min={0}
            max={100}
            step={1}
            value={Math.round(volume * 100)}
            onChange={onVolume}
            className="min-w-0 flex-1 accent-primary"
          />
        </label>
        {canSkip ? (
          <button
            type="button"
            aria-label={t("playback.nowPlaying.skipLabel", { title: item.title })}
            disabled={skip.isPending}
            onClick={() => skip.mutate()}
            className="min-h-10 shrink-0 rounded-lg border border-border bg-surface-raised px-4 text-sm text-text hover:border-primary disabled:opacity-60"
          >
            {t("playback.nowPlaying.skip")}
          </button>
        ) : null}
      </div>
      {problem !== null ? (
        <p role="alert" className="text-xs text-danger">
          {t(problem)}
        </p>
      ) : null}
    </div>
  );
}
