package com.jeeklee.loft.track.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.track.application.dto.*;
import java.io.ByteArrayInputStream;
import org.junit.jupiter.api.Test;

class UploadInputContractTest {
    @Test
    void everyUploadPathPreservesMalformedId404() {
        var service = mock(TrackService.class);
        var queries = mock(TrackQueries.class);
        var requests = new UploadRequests(service, queries);
        String caller = "0190a000-0000-7000-8000-0000000000aa";
        java.util.List<Runnable> operations = java.util.List.of(
                () -> requests.update(caller, "bad", new TrackMeta(null)),
                () -> requests.replaceCover(caller, "bad", new CoverInput(new ByteArrayInputStream(new byte[0]))),
                () -> requests.delete(caller, "bad"));
        operations.forEach(op -> assertThatThrownBy(op::run).isInstanceOfSatisfying(AbstractException.class, e -> {
            assertThat(e.errorCode().getType().status()).isEqualTo(404);
            assertThat(e.errorCode().getCode()).isEqualTo("UPL-004");
        }));
        verifyNoInteractions(service, queries);
    }
}
