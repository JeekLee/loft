package com.jeeklee.loft.studio.domain.exception;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.shared.exception.*;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class StudioEventErrorCodeTest {
    @Test
    void codesAndKoreanRefusalsAreStable() {
        assertThat(StudioEventErrorCode.values())
                .extracting(StudioEventErrorCode::getCode)
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 16)
                        .mapToObj(i -> String.format("GTH-%03d", i))
                        .toList());
        for (var e : StudioEventErrorCode.values()) {
            assertThat(e.getMessage()).isNotBlank();
            assertThat(ExceptionCreator.create(e).errorCode()).isSameAs(e);
        }
        assertThat(ExceptionCreator.create(StudioEventErrorCode.OVERLAP)).isInstanceOf(ConflictException.class);
        assertThat(ExceptionCreator.create(StudioEventErrorCode.NOT_ALLOWED)).isInstanceOf(ForbiddenException.class);
        assertThat(ExceptionCreator.create(StudioEventErrorCode.NOT_FOUND)).isInstanceOf(NotFoundException.class);
    }
}
