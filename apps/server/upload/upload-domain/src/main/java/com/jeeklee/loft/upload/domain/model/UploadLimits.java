package com.jeeklee.loft.upload.domain.model;

/** The upload limits of the M5 plan ("내 업로드 목록", ruling R14). Sizes are binary megabytes. */
public final class UploadLimits {

    private static final long MIB = 1024L * 1024L;

    /** One mp3 at most 20 MB ({@code UPL-002} above it). */
    public static final long MAX_MP3_BYTES = 20 * MIB;

    /** One cover at most 2 MB ({@code UPL-007} above it). */
    public static final long MAX_COVER_BYTES = 2 * MIB;

    /** Everything one person stores (mp3s and covers) at most 200 MB ({@code UPL-003} above it). */
    public static final long QUOTA_BYTES = 200 * MIB;

    /** Lyrics at most 10,000 code points ({@code UPL-005} above it). */
    public static final int MAX_LYRICS_CODE_POINTS = 10_000;

    /** A title is 1-100 code points after trimming ({@code UPL-006} otherwise). */
    public static final int MAX_TITLE_CODE_POINTS = 100;

    private UploadLimits() {}
}
