package com.jeeklee.loft.studio.domain.support;

import java.text.Normalizer;

/** Shared text rules of the studio's value objects: NFC, trimmed, length in code points. */
public final class Text {

    private Text() {}

    public static String normalize(String raw) {
        return Normalizer.normalize(raw, Normalizer.Form.NFC).strip();
    }

    public static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    /** True if {@code value} has any control character or line/paragraph separator (one line of plain text only). */
    public static boolean hasControlOrLineBreak(String value) {
        return value.codePoints()
                .anyMatch(cp -> Character.isISOControl(cp)
                        || Character.getType(cp) == Character.LINE_SEPARATOR
                        || Character.getType(cp) == Character.PARAGRAPH_SEPARATOR);
    }
}
