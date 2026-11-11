import { PlaylistLane } from "@/entities/playback";
import { SaveToBagButton } from "@/features/library-save";
import { useViewer } from "@/entities/viewer";
import { useQuery } from "@tanstack/react-query";
import { type CSSProperties, useCallback, useLayoutEffect, useRef, useState } from "react";

import { useClockOffset } from "@/entities/connection";
import { HALL_CHANNEL, type PlaybackItem, playbackMediaQueryOptions, usePlayback, usePlaybackState } from "@/entities/playback";
import { useWorldState } from "@/entities/world";
import { useTranslation } from "@/shared/lib/i18n";
import { soundCloudArtworkUrl, soundCloudLabels, soundCloudTrackUrl } from "@/shared/lib/soundcloud";
import { SoundCloudCredit } from "@/shared/ui/soundcloud";
import { tokens } from "@/shared/ui/tokens";
import { useSongPosition } from "../model/use-song-position";
import { LpArt } from "./LpArt";
import { PerformAlignmentNotice } from "./PerformAlignmentNotice";
import "./mini-player.css";

const now = () => Date.now();
export function miniPlayerLabels(item: PlaybackItem): { title: string; artist: string } {
  return item.source === "SOUNDCLOUD" ? soundCloudLabels(item.title, item.addedBy.name) : { title: item.title, artist: item.addedBy.name };
}

/** Only overflow moves. Each line measures independently and remains one accessible text node. */
function Marquee({ text }: { text: string }) {
  const ref = useRef<HTMLSpanElement>(null);
  const [overflow, setOverflow] = useState(0);
  useLayoutEffect(() => {
    const element = ref.current;
    if (!element) return;
    const measure = () => setOverflow(Math.max(0, element.scrollWidth - element.clientWidth));
    measure();
    if (typeof ResizeObserver === "undefined") return;
    const observer = new ResizeObserver(measure);
    observer.observe(element);
    void document.fonts?.ready.then(measure);
    return () => observer.disconnect();
  }, [text]);
  return <span ref={ref} data-marquee={overflow > 0 || undefined} className="mini-marquee" title={text}
    style={{ "--marquee-distance": `${-overflow}px` } as CSSProperties}><span>{text}</span></span>;
}

/** Presentation and local volume only: no shared playback commands or second player. */
export function MiniPlayer({ onOpen }: { onOpen: () => void }) {
  const { t } = useTranslation();
  const viewer = useViewer();
  const sound = usePlaybackState(s => s.soundCloudMetadata);
  const song = usePlaybackState(s => s.presentedNowPlaying);
  const hall = usePlaybackState(s => s.channelId === HALL_CHANNEL);
  const hallMuted = usePlaybackState(s => s.hallMuted);
  const studioVolume = usePlaybackState(s => s.volume);
  const hallVolume = usePlaybackState(s => s.hallVolume);
  const volume = hall ? hallMuted ? 0 : hallVolume : studioVolume;
  const playback = usePlayback();
  const people = useWorldState(s => Object.keys(s.people).length);
  const position = useSongPosition(song, now);
  const offset = useClockOffset();
  const serverNow = useCallback(() => now() + (offset ?? 0), [offset]);
  const item = song?.item;
  const media = useQuery({ ...playbackMediaQueryOptions(item?.itemId ?? "", serverNow), enabled: item?.source === "UPLOAD" && item.hasCover });
  const cover = item?.source === "SOUNDCLOUD" ? item.thumbnailUrl ?? soundCloudArtworkUrl(sound) : media.data?.coverUrl;
  const [failedCover, setFailedCover] = useState<string | null>(null);
  const labels = item ? item.source === "SOUNDCLOUD" ? soundCloudLabels(item.title, sound?.user?.username ?? item.addedBy.name) : miniPlayerLabels(item) : { title: t("playback.mini.empty"), artist: t("shell.people", { count: people }) };
  const previousVolume = useRef(0.8);
  return <div data-mini-player className="mini-player" style={{ "--mini-gap": tokens.spacing[3], "--mini-pad": tokens.spacing[2], "--mini-cover": tokens.spacing[12], "--mini-target": tokens.layout.phone.target, "--mini-muted": tokens.color.text.muted, "--mini-line": tokens.spacing[1] } as CSSProperties}>
    <button type="button" onClick={onOpen} aria-expanded={false} aria-label={t("shell.panelOpen")} className="mini-open">
      {cover && cover !== failedCover ? <img src={cover} onError={() => setFailedCover(cover)} alt="" style={{ imageRendering: "auto" }} className="mini-cover" /> : <LpArt spinning={false} className="mini-cover" />}
      <span className="mini-labels"><Marquee text={labels.title} /><Marquee text={labels.artist} />{!hall ? <PlaylistLane compact /> : null}<PerformAlignmentNotice item={item} mini /></span>
    </button>
    {item?.source === "SOUNDCLOUD" ? <SoundCloudCredit url={soundCloudTrackUrl(item.sourceUrl ?? sound?.permalink_url, item.sourceRef)} className="mini-credit" compact /> : null}
    {item && !hall ? <SaveToBagButton item={item} currentUserId={viewer.data?.id} compact title={labels.title} artist={labels.artist} /> : null}
    <button type="button" aria-label={t(volume > 0 ? "playback.mini.mute" : "playback.mini.unmute")} aria-pressed={volume === 0} className="mini-volume" onClick={() => {
      if (hall) {
        if (volume === 0 && hallVolume === 0) playback?.setHallVolume(0.3);
        playback?.setHallMuted(volume > 0);
        return;
      }
      if (volume > 0) previousVolume.current = volume;
      playback?.setVolume(volume > 0 ? 0 : previousVolume.current);
    }}><svg aria-hidden="true" className="size-6" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2}><path d="M11 5 6 9H3v6h3l5 4z" />{volume > 0 ? <path d="M15 8a6 6 0 0 1 0 8m3-11a10 10 0 0 1 0 14" /> : <path d="m16 9 6 6m0-6-6 6" />}</svg></button>
    <progress aria-label={t("playback.nowPlaying.progress")} value={position} max={item?.durationMs ?? 1} className="song-progress mini-progress" />
  </div>;
}
