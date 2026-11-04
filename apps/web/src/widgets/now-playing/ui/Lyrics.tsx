import { useEffect, useMemo, useRef } from "react";

import { useTranslation } from "@/shared/lib/i18n";
import { currentLineIndex, parseLrc } from "@/shared/lib/lrc";

import { textLyricsScrollTop } from "../model/lyrics-scroll";

/** LRC lyrics: the line being sung is highlighted and kept in the middle of the box (plan default). */
export function LrcLyrics({ text, positionMs }: { text: string; positionMs: number }) {
  const { t } = useTranslation();
  const lines = useMemo(() => parseLrc(text), [text]);
  const current = currentLineIndex(lines, positionMs);
  const box = useRef<HTMLOListElement>(null);

  useEffect(() => {
    const list = box.current;
    const line = list?.children[Math.max(0, current)] as HTMLElement | undefined;
    if (!list || !line) return;
    list.scrollTop = Math.max(0, line.offsetTop - list.offsetTop - (list.clientHeight - line.clientHeight) / 2);
  }, [current]);

  return (
    <ol
      ref={box}
      aria-label={t("playback.nowPlaying.lyrics")}
      className="h-24 overflow-hidden text-sm leading-relaxed scroll-smooth"
    >
      {lines.map((line, i) => (
        <li
          key={`${line.timeMs}-${i}`}
          aria-current={i === current ? "true" : undefined}
          className={i === current ? "font-semibold text-text" : "text-text-muted"}
        >
          {line.text === "" ? t("playback.nowPlaying.instrumental") : line.text}
        </li>
      ))}
    </ol>
  );
}

/** Text lyrics (no timestamps): scroll slowly with the song's progress (plan default). */
export function TextLyrics({ text, positionMs, durationMs }: { text: string; positionMs: number; durationMs: number }) {
  const { t } = useTranslation();
  const box = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const el = box.current;
    if (!el) return;
    el.scrollTop = textLyricsScrollTop(positionMs, durationMs, el.scrollHeight, el.clientHeight);
  }, [positionMs, durationMs]);

  return (
    <div
      ref={box}
      role="region"
      aria-label={t("playback.nowPlaying.lyrics")}
      className="h-24 overflow-hidden whitespace-pre-line text-sm leading-relaxed text-text-muted"
    >
      {text}
    </div>
  );
}
