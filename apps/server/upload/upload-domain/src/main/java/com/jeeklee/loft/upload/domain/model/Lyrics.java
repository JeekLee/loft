package com.jeeklee.loft.upload.domain.model;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.domain.exception.UploadErrorCode;
import java.util.Objects;
import java.util.regex.Pattern;
import org.jspecify.annotations.Nullable;

/**
 * The lyrics attached to an upload: at most {@value UploadLimits#MAX_LYRICS_CODE_POINTS} code points; LRC lyrics have
 * at least one line starting with a time tag ({@code [mm:ss]}, {@code [mm:ss.xx]} or {@code [mm:ss:xx]}). {@code
 * NONE} always has empty text.
 */
public record Lyrics(String text, LyricsKind kind) {

    private static final Pattern TIME_TAG = Pattern.compile("(?m)^\\s*\\[\\d{1,3}:\\d{1,2}(?:[.:]\\d{1,3})?]");

    public Lyrics {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(kind, "kind");
        if (kind == LyricsKind.NONE && !text.isEmpty()) {
            throw new IllegalArgumentException("NONE lyrics have no text");
        }
    }

    public static Lyrics none() {
        return new Lyrics("", LyricsKind.NONE);
    }

    /**
     * Lyrics from what a user sent. Blank text (or {@code NONE}) means no lyrics, except that LRC without text is
     * refused. Without a kind, text with a time
     * tag is LRC and anything else TEXT.
     *
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code UPL-005} more than 10,000 code points, or
     *     LRC without a time tag
     */
    public static Lyrics of(@Nullable String text, @Nullable LyricsKind kind) {
        if (kind == LyricsKind.LRC && (text == null || text.isBlank())) {
            throw ExceptionCreator.create(UploadErrorCode.INVALID_LYRICS);
        }
        if (text == null || text.isBlank() || kind == LyricsKind.NONE) {
            return none();
        }
        if (text.codePointCount(0, text.length()) > UploadLimits.MAX_LYRICS_CODE_POINTS) {
            throw ExceptionCreator.create(UploadErrorCode.INVALID_LYRICS);
        }
        boolean timed = TIME_TAG.matcher(text).find();
        LyricsKind resolved = kind == null ? (timed ? LyricsKind.LRC : LyricsKind.TEXT) : kind;
        if (resolved == LyricsKind.LRC && !timed) {
            throw ExceptionCreator.create(UploadErrorCode.INVALID_LYRICS);
        }
        return new Lyrics(text, resolved);
    }
}
