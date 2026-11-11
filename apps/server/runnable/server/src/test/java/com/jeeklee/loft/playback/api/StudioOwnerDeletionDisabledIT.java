package com.jeeklee.loft.playback.api;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.studio.application.repository.StudioRepository;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.support.IntegrationTest;
import com.jeeklee.loft.support.LoftHttp;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

@IntegrationTest
@ActiveProfiles("e2e")
@TestPropertySource(
        properties = {
            "loft.features.studio-playlist=false",
            "loft.features.playback=false",
            "loft.features.bag-library=false",
            "loft.features.perform=false",
            "loft.features.studios=false",
            "loft.features.voice=false",
            "loft.features.friends=false"
        })
class StudioOwnerDeletionDisabledIT {
    @LocalServerPort
    int port;

    @Autowired
    StudioAllocationService allocation;

    @Autowired
    StudioApplicationService applications;

    @Autowired
    StudioRepository studios;

    @Autowired
    ObjectMapper json;

    @Test
    void deletionReturnsAllocationKeepsHistoryAndAllowsSlotReuseWithFeaturesOff() throws Exception {
        var http = new LoftHttp(port);
        String cookie = http.devLogin("deleted-flags-off@example.com", "이전주인");
        var owner = new MemberId(
                json.readTree(http.get("/api/me", cookie).body()).path("id").asText());
        var approver = new MemberId(UUID.randomUUID().toString());
        var old = allocation.approve(applications.submit(owner, "이전 방", ""), approver);
        var response = http.send("DELETE", "/api/me", cookie, null, true);
        assertThat(response.statusCode()).as(response.body()).isEqualTo(204);
        assertThat(studios.findActiveByOwner(owner)).isEmpty();
        var history = studios.findById(old.studioId()).orElseThrow();
        assertThat(history.endedAt()).isNotNull();
        assertThat(history.status()).isEqualTo(com.jeeklee.loft.studio.domain.model.StudioStatus.RETURNED);
        assertThat(history.owner()).isEqualTo(owner);
        var next = new MemberId(UUID.randomUUID().toString());
        var replacement = allocation.approve(applications.submit(next, "새 방", ""), approver);
        assertThat(replacement.location()).isEqualTo(old.location());
        assertThat(replacement.studioId()).isNotEqualTo(old.studioId());
    }
}
