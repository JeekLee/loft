package com.jeeklee.loft.api.realtime;

import static org.assertj.core.api.Assertions.*;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.studio.application.service.*;
import com.jeeklee.loft.support.*;
import com.jeeklee.loft.world.application.port.StudioDirectory;
import java.time.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.*;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(properties = "loft.identity.admin-bootstrap.email=owner@example.com")
class WorldAnnouncementIT {
    @LocalServerPort
    int port;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioAllocationService allocations;

    @Autowired
    StudioDirectory directory;

    @Autowired
    com.jeeklee.loft.world.application.port.WorldExecution world;

    @Autowired
    Clock clock;

    final ObjectMapper json = new ObjectMapper();

    @Test
    void allocatedNoticeMutationsReachTheCorridorAudienceAfterCommit() throws Exception {
        var http = new LoftHttp(port);
        var login = new com.jeeklee.loft.social.MessageItSupport(http);
        var admin = login.login("owner@example.com", "사장님");
        var owner = login.login("notice-push-owner@example.com", "공지주인");
        var other = login.login("notice-push-other@example.com", "복도방문자");
        var studio = allocations
                .approve(
                        applications.submit(
                                new com.jeeklee.loft.studio.domain.model.common.MemberId(
                                        owner.id().toString()),
                                "공지방",
                                ""),
                        new com.jeeklee.loft.studio.domain.model.common.MemberId(
                                admin.id().toString()))
                .studioId()
                .value();
        var loaded = directory.load();
        world.tell(new com.jeeklee.loft.world.application.dto.WorldCommand.LoadDirectory(
                loaded.studios(), loaded.floors()));
        var tab = StudioTestClient.connect(port, other.cookie());
        try {
            tab.join();
            tab.rideTo(directory.find(studio).orElseThrow().info().floor().value());
            String base = "/api/me/studio/announcements";
            var form = json.createObjectNode()
                    .put("title", "무기한 공지")
                    .put("body", "내용")
                    .put(
                            "startDate",
                            LocalDate.now(clock.withZone(ZoneId.of("Asia/Seoul")))
                                    .toString())
                    .putNull("endDate")
                    .put("pinned", false);
            var created = http.send("POST", base, owner.cookie(), form.toString(), true);
            assertThat(created.statusCode()).as(created.body()).isEqualTo(201);
            String id = json.readTree(created.body()).path("id").asText();
            assertAnnouncementHint(tab, studio);
            form.put("title", "수정 공지").put("version", 0);
            assertThat(http.send("PUT", base + "/" + id, owner.cookie(), form.toString(), true)
                            .statusCode())
                    .isEqualTo(200);
            assertAnnouncementHint(tab, studio);
            // The owner's 'end' action is the existing take-down endpoint (M19).
            assertThat(http.send("POST", base + "/" + id + "/take-down", owner.cookie(), "{\"version\":1}", true)
                            .statusCode())
                    .isEqualTo(200);
            assertAnnouncementHint(tab, studio);
            form.remove("version");
            var second = http.send("POST", base, owner.cookie(), form.toString(), true);
            assertThat(second.statusCode()).isEqualTo(201);
            assertAnnouncementHint(tab, studio);
            String secondId = json.readTree(second.body()).path("id").asText();
            assertThat(http.send(
                                    "POST",
                                    "/api/admin/studios/" + studio + "/announcements/" + secondId + "/take-down",
                                    admin.cookie(),
                                    "{\"version\":0}",
                                    true)
                            .statusCode())
                    .isEqualTo(200);
            assertAnnouncementHint(tab, studio);
        } finally {
            tab.close();
            world.tell(new com.jeeklee.loft.world.application.dto.WorldCommand.Leave(
                    new com.jeeklee.loft.world.domain.model.common.ParticipantId(
                            other.id().toString())));
        }
    }

    private void assertAnnouncementHint(StudioTestClient tab, String studio) throws Exception {
        var hint = tab.next(message -> message.hasStudioAnnouncementsChanged()
                && message.getStudioAnnouncementsChanged().getStudioIdsList().contains(studio));
        assertThat(hint.getSeq()).isZero();
        assertThat(hint.hasScope()).isFalse();
        assertThat(hint.getStudioAnnouncementsChanged().getStudioIdsList()).contains(studio);
    }
}
