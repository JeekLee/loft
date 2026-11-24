package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;

import com.jeeklee.loft.protocol.v1.*;
import com.jeeklee.loft.social.MessageItSupport;
import com.jeeklee.loft.studio.application.dto.StudioEventCommand;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.studio.domain.model.event.StudioEventKind;
import com.jeeklee.loft.studio.domain.model.event.StudioEventSchedule;
import com.jeeklee.loft.support.*;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.*;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {"loft.features.studio-events=false", "loft.identity.admin-bootstrap.email=owner@example.com"})
class StudioEventFeatureFlagIT {
    @LocalServerPort
    int port;

    @Autowired
    StudioEventService service;

    @Autowired
    WorldStudioEventPusher pusher;

    @Autowired
    Clock clock;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioApplicationService applications;

    @Autowired
    com.jeeklee.loft.studio.application.service.StudioAllocationService allocations;

    @Test
    void everyRouteIsAbsentNoPushAndVisitIsUnknownCommand() throws Exception {
        var http = new LoftHttp(port);
        var user = new MessageItSupport(http).login("owner@example.com", "사장님");
        var member = new com.jeeklee.loft.studio.domain.model.common.MemberId(
                user.id().toString());
        var studio = allocations.approve(applications.submit(member, "이젤", ""), member);
        assertThat(http.get("/api/studios/" + studio.studioId().value() + "/easel", user.cookie())
                        .statusCode())
                .isEqualTo(404);
        for (String path : List.of(
                "/api/studios/public-1/easel",
                "/api/gatherings",
                "/api/gatherings/id",
                "/api/studios/public-1/gatherings",
                "/api/me/studio/gatherings",
                "/api/me/studio/gatherings/past",
                "/api/admin/gatherings/venues",
                "/api/admin/gatherings?venue=public-2",
                "/api/admin/gatherings/past?venue=public-2",
                "/api/admin/gatherings/counts",
                "/api/admin/studios/public-1/gatherings"))
            assertThat(http.get(path, user.cookie()).statusCode()).as(path).isEqualTo(404);
        for (String base : List.of("/api/me/studio/gatherings", "/api/admin/gatherings")) {
            assertThat(http.send("POST", base, user.cookie(), "{}", true).statusCode())
                    .isEqualTo(404);
            assertThat(http.send("PUT", base + "/id", user.cookie(), "{}", true).statusCode())
                    .isEqualTo(404);
            for (String op : List.of("cancel", "end"))
                assertThat(http.send("POST", base + "/id/" + op, user.cookie(), "{}", true)
                                .statusCode())
                        .isEqualTo(404);
        }
        assertThat(http.send("POST", "/api/admin/gatherings/id/takedown", user.cookie(), "{}", true)
                        .statusCode())
                .isEqualTo(404);
        var tab = StudioTestClient.connect(port, user.cookie());
        try {
            service.create(
                    user.id(),
                    "public-2",
                    true,
                    new StudioEventCommand(
                            "홀",
                            StudioEventKind.JAM,
                            "",
                            LocalDate.now(clock.withZone(StudioEventSchedule.KST))
                                    .plusDays(1),
                            "21:00",
                            "22:00",
                            false,
                            UUID.randomUUID()));
            pusher.flush();
            var today = LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul")));
            assertThat(http.send(
                                    "POST",
                                    "/api/me/studio/announcements",
                                    user.cookie(),
                                    "{\"title\":\"공지\",\"body\":\"\",\"startDate\":\"" + today
                                            + "\",\"endDate\":null,\"pinned\":false}",
                                    true)
                            .statusCode())
                    .isEqualTo(201);
            tab.send(ClientMessage.newBuilder()
                    .setVisitGatheringStudio(VisitGatheringStudio.newBuilder().setGatheringId("missing"))
                    .build());
            assertThat(tab.next(ServerMessage::hasError).getError().getCode()).isEqualTo("COM-400");
            tab.assertNothing(m -> m.hasGatheringsChanged() || m.hasStudioAnnouncementsChanged(), 100);
        } finally {
            tab.close();
        }
    }
}
