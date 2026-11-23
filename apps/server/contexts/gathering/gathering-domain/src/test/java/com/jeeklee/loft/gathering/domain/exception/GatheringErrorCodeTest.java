package com.jeeklee.loft.gathering.domain.exception;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class GatheringErrorCodeTest {
    @Test
    void codesAndKoreanRefusalsAreStable() {
        assertThat(GatheringErrorCode.values())
                .extracting(GatheringErrorCode::getCode)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 16)
                        .mapToObj(i -> String.format("GTH-%03d", i))
                        .toList());
        for (var e : GatheringErrorCode.values()) {
            assertThat(e.getMessage()).isNotBlank();
            assertThat(ExceptionCreator.create(e).errorCode()).isSameAs(e);
        }
        assertThat(ExceptionCreator.create(GatheringErrorCode.OVERLAP)).isInstanceOf(ConflictException.class);
        assertThat(ExceptionCreator.create(GatheringErrorCode.NOT_ALLOWED)).isInstanceOf(ForbiddenException.class);
        assertThat(ExceptionCreator.create(GatheringErrorCode.NOT_FOUND)).isInstanceOf(NotFoundException.class);
    }
}
