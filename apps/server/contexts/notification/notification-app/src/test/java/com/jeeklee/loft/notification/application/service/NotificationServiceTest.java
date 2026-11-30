package com.jeeklee.loft.notification.application.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.jeeklee.loft.notification.application.dao.NotificationDao;
import com.jeeklee.loft.notification.application.port.NotificationMembers;
import com.jeeklee.loft.notification.application.repository.NotificationRepository;
import com.jeeklee.loft.notification.domain.model.common.UserId;
import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.Notification;
import com.jeeklee.loft.notification.domain.model.notification.NotificationId;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.notification.domain.model.notification.NotificationPayload;
import com.jeeklee.loft.shared.exception.AbstractException;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;

class NotificationServiceTest {
    private final NotificationRepository repository = mock(NotificationRepository.class);
    private final NotificationDao dao = mock(NotificationDao.class);
    private final NotificationMembers members = mock(NotificationMembers.class);
    private final NotificationChanges changes = mock(NotificationChanges.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-11-12T00:00:00Z"), ZoneOffset.UTC);
    private final NotificationService service = new NotificationService(new NotificationTransactions(
            repository,
            dao,
            new com.jeeklee.loft.notification.application.service.NotificationViews(members),
            changes,
            mock(com.jeeklee.loft.notification.application.port.NotificationDeliveryState.class),
            clock));
    private final UUID user = UUID.randomUUID();

    @Test
    void studioFilterRejectsPagingAndUnknownValuesBeforeQuerying() {
        for (String filter : List.of("unknown", ""))
            assertThatThrownBy(() -> service.list(user, filter, null, null))
                    .isInstanceOfSatisfying(
                            AbstractException.class,
                            e -> assertThat(e.errorCode().getCode()).isEqualTo("NTF-002"));
        assertThatThrownBy(() -> service.list(user, "unread-studio", "", null)).isInstanceOf(AbstractException.class);
        assertThatThrownBy(() -> service.list(user, "unread-studio", null, "20"))
                .isInstanceOf(AbstractException.class);
        verifyNoInteractions(dao);
    }

    @Test
    void studioFilterUsesThirtyDayCutoffAndFiftyOneProbeWithNoCursor() {
        var item = new Notification(
                new NotificationId(UUID.randomUUID().toString()),
                new UserId(user),
                NotificationKind.STUDIO_APPROVED,
                null,
                new NotificationPayload.Studio("room", 2, 1, null),
                "filter",
                clock.instant(),
                null);
        when(dao.unreadStudio(user, clock.instant().minus(Duration.ofDays(30)), 51))
                .thenReturn(Collections.nCopies(51, item));
        when(dao.unreadCount(any(), any())).thenReturn(60L);
        var page = service.list(user, "unread-studio", null, null);
        assertThat(page.items()).hasSize(50);
        assertThat(page.nextBefore()).isNull();
        assertThat(page.unreadCount()).isEqualTo(60);
        verify(dao).unreadStudio(user, clock.instant().minus(Duration.ofDays(30)), 51);
        verifyNoInteractions(members);
    }

    @Test
    void rejectsBadLimitsCursorsAndReadSizesWithStableCodes() {
        assertThatThrownBy(() -> service.page(user, null, 0))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode().getCode()).isEqualTo("NTF-002"));
        assertThatThrownBy(() -> service.page(user, "bad", 20)).isInstanceOf(AbstractException.class);
        assertThatThrownBy(() -> service.markRead(user, List.of()))
                .isInstanceOfSatisfying(
                        AbstractException.class,
                        e -> assertThat(e.errorCode().getCode()).isEqualTo("NTF-001"));
        assertThatThrownBy(() -> service.markRead(user, Collections.nCopies(101, "x")))
                .isInstanceOf(AbstractException.class);
        verifyNoInteractions(repository, dao);
    }

    @Test
    void filtersAtThirtyDaysAndResolvesDeletedActorsInOneBatch() {
        UUID actor = UUID.randomUUID();
        var item = new Notification(
                new NotificationId(UUID.randomUUID().toString()),
                new UserId(user),
                NotificationKind.FRIEND_REQUEST_RECEIVED,
                new UserId(actor),
                new NotificationPayload.FriendRequest(FriendRequestState.PENDING),
                "key",
                clock.instant(),
                null);
        when(dao.page(eq(user), eq(clock.instant().minus(Duration.ofDays(30))), isNull(), eq(21)))
                .thenReturn(List.of(item));
        when(members.findAll(Set.of(actor))).thenReturn(Map.of());
        var page = service.page(user, null, 20);
        assertThat(page.items().getFirst().actor().displayName()).isNull();
        assertThat(page.items().getFirst().actor().tag()).isNull();
        assertThat(page.nextBefore()).isNull();
        verify(members).findAll(Set.of(actor));
    }

    @Test
    void readPublishesOnlyIdsReturnedByTheAtomicUpdate() {
        when(repository.markRead(eq(user), anyList(), eq(clock.instant()))).thenReturn(List.of("changed"));
        service.markRead(user, List.of("changed", "already-read", "foreign", "unknown"));
        verify(changes).changed(user, List.of("changed"));
    }

    @Test
    void readScopesIdsToOwnerAndNotifiesEvenIfAllUnknown() {
        when(repository.markRead(user, List.of("foreign", "unknown"), clock.instant()))
                .thenReturn(List.of());
        service.markRead(user, List.of("foreign", "unknown"));
        verify(repository).markRead(user, List.of("foreign", "unknown"), clock.instant());
        verify(changes).changed(user, List.of());
    }
}
