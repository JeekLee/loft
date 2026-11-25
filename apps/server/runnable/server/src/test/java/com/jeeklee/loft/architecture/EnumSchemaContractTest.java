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
}
