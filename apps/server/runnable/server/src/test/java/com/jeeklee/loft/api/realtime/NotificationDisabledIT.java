package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.notification.application.service.NotificationService;
import com.jeeklee.loft.protocol.v1.ServerMessage;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.support.*;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.*;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.features.notifications=false")
class NotificationDisabledIT {
    @LocalServerPort
    int port;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    NotificationService notifications;

    @Autowired
    StudioNoticeService studioNotices;

    @Test
    void storesSocialLifecycleWithFlagOffAndDoesNotPush() throws Exception {
        var http = new LoftHttp(port);
        String a = http.devLogin("social-notification-off-a@example.com", "친구가");
        String b = http.devLogin("social-notification-off-b@example.com", "친구나");
        var json = new ObjectMapper();
        String aid = json.readTree(http.get("/api/me", a).body()).path("id").asText();
        String bid = json.readTree(http.get("/api/me", b).body()).path("id").asText();
        var client = StudioTestClient.connect(port, b);
        try {
            assertThat(http.send("POST", "/api/friends/requests", a, "{\"userId\":\"" + bid + "\"}", true)
                            .statusCode())
                    .isEqualTo(201);
            assertThat(notifications.page(UUID.fromString(bid), null, 20).items())
                    .hasSize(1);
            assertThat(http.send("POST", "/api/friends/requests/" + aid + "/decline", b, null, true)
                            .statusCode())
                    .isEqualTo(204);
            assertThat(notifications
                            .page(UUID.fromString(bid), null, 20)
                            .items()
                            .getFirst()
                            .friendRequest()
                            .state()
                            .name())
                    .isEqualTo("DECLINED");
            client.assertNothing(ServerMessage::hasNotificationsChanged, 200);
            assertThat(http.get("/api/me/notifications", b).statusCode()).isEqualTo(404);
        } finally {
            client.close();
        }
    }

    @Test
    void storesStudioResultsButApiIs404AndNoNotificationPush() throws Exception {
        var http = new LoftHttp(port);
        String cookie = http.devLogin("notification-off@example.com", "꺼진알림");
        var json = new ObjectMapper();
        String id = json.readTree(http.get("/api/me", cookie).body()).get("id").asText();
        var client = StudioTestClient.connect(port, cookie);
        try {
            allocation.reject(
                    applications.submit(new MemberId(id), "음악방", ""),
                    new MemberId(UUID.randomUUID().toString()),
                    "이유");
            assertThat(notifications.page(UUID.fromString(id), null, 20).items())
                    .hasSize(1);
            assertThat(http.get("/api/me/notifications", cookie).statusCode()).isEqualTo(404);
            assertThat(http.get("/api/me/notifications?filter=unread-studio", cookie)
                            .statusCode())
                    .isEqualTo(404);
            assertThat(http.send("POST", "/api/me/notifications/read", cookie, "{\"ids\":[\"x\"]}", true)
                            .statusCode())
                    .isEqualTo(404);
            assertThat(client.next(ServerMessage::hasStudioNotice).hasStudioNotice())
                    .isTrue();
            var member = new MemberId(id);
            studioNotices.ackNotice(
                    member, studioNotices.notices(member).getFirst().id());
            assertThat(notifications
                            .page(UUID.fromString(id), null, 20)
                            .items()
                            .getFirst()
                            .read())
                    .isTrue();
            client.assertNothing(ServerMessage::hasNotificationsChanged, 200);
            assertThat(json.readTree(http.get("/api/me/studio", cookie).body())
                            .get("notices")
                            .size())
                    .isEqualTo(0);
        } finally {
            client.close();
        }
    }
}
