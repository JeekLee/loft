package com.jeeklee.loft.moderation.domain.model;

import com.jeeklee.loft.moderation.domain.model.common.MemberId;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class MemberIdTest {

    @Test
    void canonicalLowercaseUuid() {
        MemberId id = new MemberId("0190F5A0-0000-7000-8000-00000000000A");

        assertThat(id.value()).isEqualTo("0190f5a0-0000-7000-8000-00000000000a");
        assertThat(id.uuid()).isEqualTo(UUID.fromString("0190f5a0-0000-7000-8000-00000000000a"));
        assertThat(MemberId.of(id.uuid())).isEqualTo(id);
    }

    @Test
    void rejectsNonUuids() {
        assertThatThrownBy(() -> new MemberId("nope")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new MemberId("1-1-1-1-1")).isInstanceOf(IllegalArgumentException.class);
    }
}
