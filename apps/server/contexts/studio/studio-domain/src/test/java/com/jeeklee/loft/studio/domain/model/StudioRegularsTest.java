package com.jeeklee.loft.studio.domain.model;

import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;

import static org.assertj.core.api.Assertions.*;

import java.time.Instant;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StudioRegularsTest {
    @Test
    void selfIsRefusedAndDuplicateIsIdempotentEvenAtCapacity() {
        var owner = new MemberId("00000000-0000-0000-0000-000000000001");
        var regulars = new StudioRegulars(new StudioId("studio"), Map.of());
        var empty = regulars;
        assertThatThrownBy(() -> empty.add(owner, owner, Instant.EPOCH)).hasMessageContaining("owner");
        for (int i = 0; i < 50; i++)
            regulars =
                    regulars.add(owner, new MemberId(String.format("00000000-0000-0000-0001-%012d", i)), Instant.EPOCH);
        var full = regulars;
        assertThat(full.add(owner, new MemberId("00000000-0000-0000-0001-000000000000"), Instant.MAX))
                .isEqualTo(full);
        assertThatThrownBy(() -> full.add(owner, new MemberId("00000000-0000-0000-0002-000000000000"), Instant.EPOCH))
                .hasMessageContaining("50");
    }
}
