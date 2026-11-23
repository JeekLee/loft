package com.jeeklee.loft.message.domain.model;

import com.jeeklee.loft.message.domain.model.message.MessageBody;

import static org.assertj.core.api.Assertions.*;

import java.util.Optional;
import org.junit.jupiter.api.Test;

class MessageBodyTest {
    @Test
    void keepsTextAsTypedIncludingNewlinesAndMarkup() {
        assertThat(MessageBody.parse("  안녕\n<b>hi</b> https://x.y  ").map(MessageBody::value))
                .contains("  안녕\n<b>hi</b> https://x.y  ");
    }

    @Test
    void stripsC0ControlsExceptNewline() {
        assertThat(MessageBody.parse("a\u0000b\tc\r\nd\u001fe\u007f").map(MessageBody::value))
                .contains("abc\nde\u007f");
    }

    /** Final review serverA m5: bidi embedding, override and isolate controls could reorder a preview or evidence. */
    @Test
    void stripsBidiEmbeddingOverrideAndIsolateControls() {
        String controls = "\u202a\u202b\u202c\u202d\u202e\u2066\u2067\u2068\u2069";
        assertThat(MessageBody.parse("a" + controls + "b\u202egnp.exe").map(MessageBody::value))
                .contains("abgnp.exe");
        assertThat(MessageBody.parse(controls)).isEmpty();
        // Neighbours stay: LRM/RLM and the zero-width characters are not reordering controls.
        assertThat(MessageBody.parse("a\u200eb\u200fc\u2029d").map(MessageBody::value))
                .contains("a\u200eb\u200fc\u2029d");
    }

    @Test
    void rejectsEmptyBlankAndControlOnly() {
        assertThat(MessageBody.parse("")).isEmpty();
        assertThat(MessageBody.parse(" \n 　 ")).isEmpty();
        assertThat(MessageBody.parse("\u0001\u0002")).isEmpty();
        assertThat(MessageBody.parse(null)).isEmpty();
    }

    @Test
    void invisibleAndSpaceLikeFillersAreBlankButStoredAsTyped() {
        for (String filler : new String[] {
            "\u3164", "\u200b", "\u200c", "\u200d", "\u2060", "\ufeff", "\u115f", "\u1160", "\u00a0", "\u2003",
            "\u3000", "\u202f"
        }) {
            assertThat(MessageBody.parse(filler))
                    .as("U+%04X", (int) filler.charAt(0))
                    .isEmpty();
            assertThat(MessageBody.parse(" " + filler + "\n" + filler)).isEmpty();
        }
        assertThat(MessageBody.parse("\u3164안녕\u200b").map(MessageBody::value)).contains("\u3164안녕\u200b");
    }

    @Test
    void countsCodePointsNotUtf16Units() {
        String emoji = "😀".repeat(500); // 1000 UTF-16 units, 500 code points
        assertThat(MessageBody.parse(emoji)).isPresent();
        assertThat(MessageBody.parse(emoji + "a")).isEmpty();
        assertThat(MessageBody.parse("가".repeat(500))).isPresent();
        assertThat(MessageBody.parse("가".repeat(501))).isEmpty();
    }

    @Test
    void controlsAreStrippedBeforeCounting() {
        assertThat(MessageBody.parse("가".repeat(500) + "\u0000\u0000")).isPresent();
    }

    @Test
    void previewIsOneLineOfAtMost80CodePoints() {
        MessageBody shortBody = MessageBody.parse("첫 줄\n둘째 줄").orElseThrow();
        assertThat(shortBody.preview()).isEqualTo("첫 줄 둘째 줄");
        MessageBody exactly = MessageBody.parse("😀".repeat(80)).orElseThrow();
        assertThat(exactly.preview()).isEqualTo("😀".repeat(80));
        MessageBody longBody = MessageBody.parse("😀".repeat(81)).orElseThrow();
        assertThat(longBody.preview()).isEqualTo("😀".repeat(79) + "…");
        assertThat(longBody.preview().codePointCount(0, longBody.preview().length()))
                .isEqualTo(80);
    }

    @Test
    void storedValuesAreTrusted() {
        assertThat(MessageBody.stored("x").value()).isEqualTo("x");
        assertThat(Optional.of(MessageBody.stored("x"))).isPresent();
    }
}
