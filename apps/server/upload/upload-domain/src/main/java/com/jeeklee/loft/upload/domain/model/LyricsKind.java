package com.jeeklee.loft.upload.domain.model;

/** What the lyrics of an upload are: none, plain text, or LRC (lines with {@code [mm:ss.xx]} time tags). */
public enum LyricsKind {
    NONE,
    TEXT,
    LRC
}
