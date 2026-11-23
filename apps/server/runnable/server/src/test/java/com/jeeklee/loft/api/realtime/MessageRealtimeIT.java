package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.message.MessageItSupport;
import com.jeeklee.loft.message.MessageItSupport.Login;
import com.jeeklee.loft.message.application.service.MessageService;
import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.support.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** Ruling R11 on real sockets: after commit only, both participants, every tab (also unjoined), own point of view. */
@IntegrationTest
@ActiveProfiles("e2e")
class MessageRealtimeIT {
    @LocalServerPort
    int port;

    @Autowired
    MessageService messages;

    @Autowired
    PlatformTransactionManager manager;

    @Autowired
    CommittedEventRecorder committed;

    @Test
    void sendAndReadReachBothParticipantsOnEveryTabAfterCommit() throws Exception {
        var http = new LoftHttp(port);
        var api = new MessageItSupport(http);
        Login luna = api.login("msg-push-luna@example.com", "푸시루나");
        Login sol = api.login("msg-push-sol@example.com", "푸시솔라");
        Login eve = api.login("msg-push-eve@example.com", "푸시이브");
        var lunaOne = StudioTestClient.connect(port, luna.cookie());
        var lunaTwo = StudioTestClient.connect(port, luna.cookie());
        var solTab = StudioTestClient.connect(port, sol.cookie());
        var eveTab = StudioTestClient.connect(port, eve.cookie());
        try {
            var sent = api.sent(luna, sol.id(), "안녕\n둘째 줄");
            String id = sent.path("message").path("id").asText();
            String conversation = sent.path("conversation").path("id").asText();

            for (var tab : java.util.List.of(lunaOne, lunaTwo)) {
                var m = tab.next(ServerMessage::hasMessagesChanged);
                assertThat(m.getSeq()).isZero();
                var mine = m.getMessagesChanged();
                assertThat(mine.getConversation().getId()).isEqualTo(conversation);
                assertThat(mine.getConversation().getLastMessage().getSenderIsMe())
                        .isTrue();
                assertThat(mine.getConversation().getCounterpart().getUserId())
                        .isEqualTo(sol.id().toString());
                assertThat(mine.getConversation().getUnreadCount()).isZero();
                assertThat(mine.getAddedList()).singleElement().satisfies(item -> {
                    assertThat(item.getId()).isEqualTo(id);
                    assertThat(item.getBody()).isEqualTo("안녕\n둘째 줄");
                });
                assertThat(mine.getUnreadConversations()).isZero();
                assertThat(mine.hasCounterpartReadUpTo()).isFalse();
            }
            var theirs = solTab.next(ServerMessage::hasMessagesChanged).getMessagesChanged();
            assertThat(theirs.getConversation().getLastMessage().getSenderIsMe())
                    .isFalse();
            assertThat(theirs.getConversation().getCounterpart().getDisplayName())
                    .isEqualTo(luna.name());
            assertThat(theirs.getConversation().getUnreadCount()).isEqualTo(1);
            assertThat(theirs.getUnreadConversations()).isEqualTo(1);
            assertThat(theirs.getAddedCount()).isEqualTo(1);

            assertThat(api.read(sol, conversation, id).statusCode()).isEqualTo(200);
            var receipt = lunaOne.next(ServerMessage::hasMessagesChanged).getMessagesChanged();
            assertThat(receipt.getCounterpartReadUpTo()).isEqualTo(id);
            assertThat(receipt.getAddedCount()).isZero();
            lunaTwo.next(ServerMessage::hasMessagesChanged);
            var badge = solTab.next(ServerMessage::hasMessagesChanged).getMessagesChanged();
            assertThat(badge.getUnreadConversations()).isZero();
            assertThat(badge.getConversation().getUnreadCount()).isZero();

            eveTab.assertNothing(ServerMessage::hasMessagesChanged, 150);
            lunaOne.assertNothing(ServerMessage::hasMessagesChanged, 100);
        } finally {
            lunaOne.close();
            lunaTwo.close();
            solTab.close();
            eveTab.close();
        }
    }

    @Test
    void aRolledBackSendPushesAndPublishesNothing() throws Exception {
        var http = new LoftHttp(port);
        var api = new MessageItSupport(http);
        Login luna = api.login("msg-rollback-luna@example.com", "취소루나");
        Login sol = api.login("msg-rollback-sol@example.com", "취소솔라");
        var lunaTab = StudioTestClient.connect(port, luna.cookie());
        var solTab = StudioTestClient.connect(port, sol.cookie());
        try {
            new TransactionTemplate(manager).executeWithoutResult(s -> {
                messages.send(
                        new UserId(luna.id()),
                        sol.id().toString(),
                        "취소",
                        UUID.randomUUID().toString());
                s.setRollbackOnly();
            });
            lunaTab.assertNothing(ServerMessage::hasMessagesChanged, 150);
            solTab.assertNothing(ServerMessage::hasMessagesChanged, 150);
            assertThat(committed.events())
                    .noneMatch(e -> e.getClass().getPackageName().startsWith("com.jeeklee.loft.message"));
            assertThat(MessageItSupport.json(api.conversations(sol)).path("items"))
                    .isEmpty();
        } finally {
            lunaTab.close();
            solTab.close();
        }
    }

    @Test
    void theCounterpartGetsATombstoneWhenTheOtherAccountIsDeleted() throws Exception {
        var http = new LoftHttp(port);
        var api = new MessageItSupport(http);
        Login luna = api.login("msg-tomb-luna@example.com", "남은루나");
        Login sol = api.login("msg-tomb-sol@example.com", "떠난솔라");
        String conversation =
                api.sent(sol, luna.id(), "잘 있어").path("conversation").path("id").asText();
        var lunaTab = StudioTestClient.connect(port, luna.cookie());
        try {
            assertThat(http.send("DELETE", "/api/me", sol.cookie(), null, true).statusCode())
                    .isEqualTo(204);
            var tomb = lunaTab.next(ServerMessage::hasMessagesChanged).getMessagesChanged();
            assertThat(tomb.getConversation().getId()).isEqualTo(conversation);
            assertThat(tomb.getConversation().getCounterpart().getDeleted()).isTrue();
            assertThat(tomb.getConversation().getCounterpart().hasDisplayName()).isFalse();
            assertThat(tomb.getConversation().hasLastMessage()).isFalse();
            assertThat(tomb.getConversation().getCanSend()).isFalse();
            assertThat(tomb.getConversation().getRefusal()).isEqualTo("MSG-002");
            assertThat(tomb.getUnreadConversations()).isZero();
            assertThat(tomb.getAddedCount()).isZero();
        } finally {
            lunaTab.close();
        }
    }
}
