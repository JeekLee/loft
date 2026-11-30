package com.jeeklee.loft.playback.application.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.playback.application.port.*;
import com.jeeklee.loft.playback.domain.model.channel.ChannelId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

class PlaybackRealtimeServiceTest {
    private final PlaybackEngine engine = mock(PlaybackEngine.class);
    private final PerformMarginService margins = mock(PerformMarginService.class);
    private final PlaybackAudience audience = mock(PlaybackAudience.class);
    private final PlaybackRealtime output = mock(PlaybackRealtime.class);
    private final List<Runnable> work = new ArrayList<>();
    private final PlaybackRealtimeService service =
            new PlaybackRealtimeService(engine, margins, audience, (connection, task) -> work.add(task), output);

    @Test
    void baselineOnlyCapturesTheFenceOnTheActorAndAReadFailureStillAnswersEmpty() {
        when(engine.stateOf(ChannelId.HALL)).thenThrow(new IllegalStateException("database down"));
        service.afterBaseline("user", "socket", "hall", 7, 19);
        verifyNoInteractions(engine, output);
        assertThat(work).hasSize(1);
        work.removeFirst().run();
        verify(output).reply(new PlaybackAudience.Target("user", "socket", "hall", 7, 19), null);
    }

    @Test
    void marginChecksCurrentConnectionMembershipOnTheWorker() {
        when(audience.channelOf("user")).thenReturn(Optional.of("studio:public-1"));
        when(audience.connections("studio:public-1")).thenReturn(Set.of("replacement"));
        service.margin("user", "old-socket", "item", 100, 1, -10, 30);
        verifyNoInteractions(audience, margins);
        work.removeFirst().run();
        verifyNoInteractions(margins);
    }

    @Test
    void absenceAndUnauthenticatedRequestsAnswerEmptyWithoutReadingTheDatabase() {
        var target = new PlaybackAudience.Target("user", "socket", null, 1, 0);
        when(audience.target("user", "socket")).thenReturn(target);
        service.request("user", "socket");
        work.removeFirst().run();
        verify(output).reply(target, null);
        service.request(null, "anonymous");
        verify(output).empty("anonymous");
        verifyNoInteractions(engine);
    }
}
