package com.jeeklee.loft.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.jeeklee.loft.moderation.api.request.ReportRequest;
import com.jeeklee.loft.moderation.api.response.ReportResponse;
import com.jeeklee.loft.moderation.api.response.ReportSubjectResponse;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import com.jeeklee.loft.moderation.domain.model.report.ReportSubject;
import com.jeeklee.loft.notification.api.response.NotificationResponses;
import com.jeeklee.loft.notification.domain.model.notification.FriendRequestState;
import com.jeeklee.loft.notification.domain.model.notification.NotificationKind;
import com.jeeklee.loft.playback.api.request.*;
import com.jeeklee.loft.playback.api.response.*;
import com.jeeklee.loft.playback.domain.model.channel.ItemSource;
import com.jeeklee.loft.playback.domain.model.channel.QueuePolicy;
import com.jeeklee.loft.social.api.api.MessagesApi;
import com.jeeklee.loft.social.api.request.FriendRequests;
import com.jeeklee.loft.social.api.response.MessageResponses;
import com.jeeklee.loft.social.domain.model.message.MessageKind;
import com.jeeklee.loft.social.domain.model.request.FriendRules;
import com.jeeklee.loft.social.domain.model.setting.ReceiveSetting;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.Arrays;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** ADR-0049: hand-written String schemas must track the authoritative domain enums exactly. */
class EnumSchemaContractTest {
    private record Field(Class<?> owner, String name) {}

    private static final Map<Field, Class<? extends Enum<?>>> MIRRORS = Map.ofEntries(
            Map.entry(
                    new Field(com.jeeklee.loft.identity.api.response.ViewerResponse.class, "role"),
                    com.jeeklee.loft.identity.domain.model.user.Role.class),
            Map.entry(
                    new Field(com.jeeklee.loft.identity.api.response.ViewerResponse.class, "onboarding"),
                    com.jeeklee.loft.identity.domain.model.user.OnboardingStep.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.api.DoorApi.PlateRequest.class, "color"),
                    com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.response.MyStudioResponse.class, "plateColor"),
                    com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.response.StudioInfoResponse.class, "plateColor"),
                    com.jeeklee.loft.studio.domain.model.studio.DoorPlateColor.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.response.StudioInfoResponse.class, "kind"),
                    com.jeeklee.loft.studio.domain.model.studio.StudioKind.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.response.AdminStudioResponse.class, "kind"),
                    com.jeeklee.loft.studio.domain.model.studio.StudioKind.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.response.StudioEventResponses.Item.class, "kind"),
                    com.jeeklee.loft.studio.domain.model.event.StudioEventKind.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.response.StudioEventResponses.Item.class, "state"),
                    com.jeeklee.loft.studio.domain.model.event.StudioEventState.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.response.StudioEventResponses.Item.class, "cancelReason"),
                    com.jeeklee.loft.studio.domain.model.event.CancelReason.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.response.StudioEventResponses.TakenDown.class, "state"),
                    com.jeeklee.loft.studio.domain.model.event.StudioEventState.class),
            Map.entry(
                    new Field(com.jeeklee.loft.studio.api.api.StudioAnnouncementApi.AnnouncementItem.class, "state"),
                    com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement.State.class),
            Map.entry(new Field(QueueAddRequest.class, "source"), ItemSource.class),
            Map.entry(new Field(HallAddRequest.class, "source"), ItemSource.class),
            Map.entry(new Field(QueuePolicyRequest.class, "policy"), QueuePolicy.class),
            Map.entry(new Field(PlaybackItemResponse.class, "source"), ItemSource.class),
            Map.entry(new Field(PlaybackResponse.class, "queuePolicy"), QueuePolicy.class),
            Map.entry(
                    new Field(com.jeeklee.loft.track.api.response.LibraryResponses.Item.class, "source"),
                    com.jeeklee.loft.track.domain.model.library.LibraryEntry.Source.class),
            Map.entry(
                    new Field(com.jeeklee.loft.track.api.response.LibraryResponses.Queued.class, "source"),
                    ItemSource.class),
            Map.entry(new Field(MessageResponses.Item.class, "kind"), MessageKind.class),
            Map.entry(new Field(MessageResponses.LastMessageView.class, "kind"), MessageKind.class),
            Map.entry(new Field(FriendRequests.Result.class, "result"), FriendRules.Result.class),
            Map.entry(new Field(MessagesApi.Settings.class, "receive"), ReceiveSetting.class),
            Map.entry(new Field(MessagesApi.ReportRequest.class, "reason"), ReportReason.class),
            Map.entry(new Field(NotificationResponses.Item.class, "kind"), NotificationKind.class),
            Map.entry(new Field(NotificationResponses.FriendRequest.class, "state"), FriendRequestState.class),
            Map.entry(new Field(ReportRequest.class, "reason"), ReportReason.class),
            Map.entry(new Field(ReportResponse.class, "reason"), ReportReason.class),
            Map.entry(new Field(ReportSubjectResponse.class, "kind"), ReportSubject.Kind.class));

    @Test
    void factoriesRejectJacksonUnknownValuesWithTheSameHttpError() {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        for (String value : java.util.List.of("", " ", "01", "-1", "unknown")) {
            org.assertj.core.api.Assertions.assertThatThrownBy(
                            () -> mapper.readValue(mapper.writeValueAsString(value), ItemSource.class))
                    .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> ItemSource.of(value))
                    .isInstanceOfSatisfying(com.jeeklee.loft.shared.exception.AbstractException.class, error -> {
                        assertThat(error.errorCode().getType().status()).isEqualTo(400);
                        assertThat(error.errorCode().getCode()).isEqualTo("COM-400");
                    });
            org.assertj.core.api.Assertions.assertThatThrownBy(
                            () -> mapper.readValue(mapper.writeValueAsString(value), QueuePolicy.class))
                    .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
            org.assertj.core.api.Assertions.assertThatThrownBy(() -> QueuePolicy.of(value))
                    .isInstanceOfSatisfying(com.jeeklee.loft.shared.exception.AbstractException.class, error -> {
                        assertThat(error.errorCode().getType().status()).isEqualTo(400);
                        assertThat(error.errorCode().getCode()).isEqualTo("COM-400");
                    });
        }
    }

    @Test
    void factoriesPreserveJacksonEnumCoercion() throws Exception {
        var mapper = new com.fasterxml.jackson.databind.ObjectMapper();
        for (String json : java.util.List.of("0", "1", "\"0\"", "\" UPLOAD \"", "\"SOUNDCLOUD\"")) {
            assertThat(ItemSource.of(mapper.readValue(json, String.class)))
                    .as(json)
                    .isEqualTo(mapper.readValue(json, ItemSource.class));
        }
        for (String json : java.util.List.of("0", "1", "\"0\"", "\" ANYONE \"", "\"OWNER_AND_REGULARS\"")) {
            assertThat(QueuePolicy.of(mapper.readValue(json, String.class)))
                    .as(json)
                    .isEqualTo(mapper.readValue(json, QueuePolicy.class));
        }
    }

    @Test
    void enumSchemasMatchDomainConstantsExactly() throws Exception {
        for (var entry : MIRRORS.entrySet()) {
            var field = entry.getKey().owner().getDeclaredField(entry.getKey().name());
            assertThat(field.getAnnotation(Schema.class).allowableValues())
                    .as(field.toString())
                    .containsExactly(Arrays.stream(entry.getValue().getEnumConstants())
                            .map(Enum::name)
                            .toArray(String[]::new));
        }
        // Moved from social-infra: the adapter no longer compiles against moderation-domain.
        assertThat(Arrays.stream(com.jeeklee.loft.social.application.port.MessageReports.Reason.values())
                        .map(Enum::name))
                .containsExactly(
                        Arrays.stream(ReportReason.values()).map(Enum::name).toArray(String[]::new));
    }

    @Test
    void existingDesignWireIdsAndPendingSubsetRetainTheirDomainMeaning() throws Exception {
        var design = com.jeeklee.loft.studio.api.api.StudioDesignApi.DesignRequest.class
                .getDeclaredField("design")
                .getAnnotation(Schema.class);
        assertThat(design.allowableValues())
                .containsExactly(Arrays.stream(com.jeeklee.loft.studio.domain.model.studio.StudioDesign.values())
                        .map(com.jeeklee.loft.studio.domain.model.studio.StudioDesign::id)
                        .toArray(String[]::new));
        var pending = com.jeeklee.loft.studio.api.response.MyStudioApplicationResponse.class
                .getDeclaredField("status")
                .getAnnotation(Schema.class);
        assertThat(pending.allowableValues())
                .containsExactly(com.jeeklee.loft.studio.domain.model.application.ApplicationStatus.PENDING.name());
    }
}
