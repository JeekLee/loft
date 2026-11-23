package com.jeeklee.loft.world.domain.model;

import com.jeeklee.loft.world.domain.model.presence.ChatText;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ChatTextTest {

    @Test
    void trimsAndKeepsTheText() {
        assertThat(ChatText.parse("  안녕 하세요 \n")).map(ChatText::value).contains("안녕 하세요");
    }

    @Test
    void rejectsEmptyAfterTrim() {
        assertThat(ChatText.parse("")).isEmpty();
        assertThat(ChatText.parse(" \t　 ")).isEmpty();
    }

    @Test
    void countsCodePointsNotUtf16Units() {
        String eighty = "😂".repeat(80);
        assertThat(ChatText.parse(eighty)).isPresent();
        assertThat(ChatText.parse(eighty + "a")).isEmpty();
        assertThat(ChatText.parse("a".repeat(80))).isPresent();
        assertThat(ChatText.parse("a".repeat(81))).isEmpty();
    }
}
