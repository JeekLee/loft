import { useState } from "react";

import type { LyricsKindDto } from "@/shared/api/uploads";

import { detectLyricsKind } from "./upload-rules";

export type LyricsDraft = {
  text: string;
  /** What is sent: NONE when there is no text, else the guess or the user's choice. */
  kind: LyricsKindDto;
  /** The user picked the kind; later edits of the text no longer re-guess it. */
  chosen: boolean;
};

export const lyricsDraftOf = (text: string, kind?: LyricsKindDto): LyricsDraft => ({
  text,
  kind: text.trim() === "" ? "NONE" : (kind ?? detectLyricsKind(text)),
  chosen: kind !== undefined && kind !== "NONE",
});

/** Lyrics text plus its kind, guessed from the text (`[mm:ss]` lines → LRC) until the user picks one. */
export function useLyricsDraft(initial: LyricsDraft = lyricsDraftOf("")) {
  const [draft, setDraft] = useState(initial);
  return {
    draft,
    setText: (text: string) =>
      setDraft((d) => ({
        text,
        kind: text.trim() === "" ? "NONE" : d.chosen && d.kind !== "NONE" ? d.kind : detectLyricsKind(text),
        chosen: d.chosen,
      })),
    /** A whole new text (a loaded .lrc / .txt file): guessed again. */
    replaceText: (text: string) => setDraft(lyricsDraftOf(text)),
    choose: (kind: "TEXT" | "LRC") => setDraft((d) => ({ ...d, kind: d.text.trim() === "" ? "NONE" : kind, chosen: true })),
    reset: (next: LyricsDraft) => setDraft(next),
  };
}

export type LyricsDraftControl = ReturnType<typeof useLyricsDraft>;
