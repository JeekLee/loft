package com.jeeklee.loft.api.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jeeklee.loft.bulletin.application.service.NoticeAdminService;
import com.jeeklee.loft.moderation.application.service.ReportService;
import com.jeeklee.loft.moderation.domain.model.report.ReportReason;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.social.application.service.BlockService;
import com.jeeklee.loft.social.application.service.MessageSettingsService;
import com.jeeklee.loft.social.application.service.MessageSettingsTransactions;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/** Parsing moved to app; the production error handler must retain the exact status and JSON body. */
class PrimitiveBoundaryErrorsTest {
    private static final String CALLER = "0190f5a0-0000-7000-8000-000000000001";
    private static final String NOW = "2026-11-25T00:00:00Z";
    private final GlobalExceptionHandler handler =
            new GlobalExceptionHandler(Clock.fixed(Instant.parse(NOW), ZoneOffset.UTC));
    private final BlockService blocks = mock(BlockService.class, CALLS_REAL_METHODS);
    private final NoticeAdminService notices = mock(NoticeAdminService.class, CALLS_REAL_METHODS);
    private final ReportService reports = mock(ReportService.class, CALLS_REAL_METHODS);

    @Test
    void malformedBlockTargetsKeepCom400() {
        error(() -> blocks.blockForCaller(CALLER, "bad"), 400, "COM-400", "Invalid request");
        error(() -> blocks.unblockForCaller(CALLER, "bad"), 400, "COM-400", "Invalid request");
    }

    @Test
    void malformedNoticeIdsKeepCom404() {
        error(() -> notices.editForCaller(CALLER, "bad", "title", "body", false), 404, "COM-404", "Resource not found");
        error(() -> notices.deleteForCaller(CALLER, "bad"), 404, "COM-404", "Resource not found");
    }

    @Test
    void malformedReportMemberKeepsCom400() {
        error(() -> reports.file(CALLER, "bad", null, null, "SPAM", null), 400, "COM-400", "Invalid request");
    }

    @Test
    void unknownReportReasonKeepsJacksonCom400EvenBeforeSubjectValidation() {
        error(() -> reports.file(CALLER, null, null, null, "UNKNOWN", null), 400, "COM-400", "Invalid request");
    }

    @Test
    void reportReasonKeepsJacksonWhitespaceAndOrdinalCoercion() throws Exception {
        var mapper = new ObjectMapper();
        for (String json : new String[] {"\"SPAM\"", "\" SPAM \"", "0", "1", "3", "-0", "\"1\""}) {
            var request = mapper.readValue(
                    "{\"reason\":" + json + "}", com.jeeklee.loft.moderation.api.request.ReportRequest.class);
            assertThat(ReportReason.of(request.reason()))
                    .as(json)
                    .isEqualTo(mapper.readValue(json, ReportReason.class));
        }
    }

    @Test
    void reportReasonRejectsSameOutOfRangeTokensAndQuotedOrdinalFormsAsJackson() {
        var mapper = new ObjectMapper();
        for (String json :
                new String[] {"-1", "4", "2147483648", "\"4\"", "\"-0\"", "\"02\"", "1.0", "true", "[]", "{}"}) {
            assertThat(catchThrowable(() -> mapper.readValue(json, ReportReason.class)))
                    .as("base %s", json)
                    .isInstanceOf(com.fasterxml.jackson.core.JsonProcessingException.class);
            assertThat(catchThrowable(() -> {
                        var request = mapper.readValue(
                                "{\"reason\":" + json + "}",
                                com.jeeklee.loft.moderation.api.request.ReportRequest.class);
                        ReportReason.of(request.reason());
                    }))
                    .as("raw String boundary %s", json)
                    .isNotNull();
        }
    }

    @Test
    void leadingZeroOrdinalRemainsInvalid() {
        error(() -> reports.file(CALLER, null, null, null, "02", null), 400, "COM-400", "Invalid request");
    }

    @Test
    void reportSubjectPoliciesKeepTheirExistingErrors() {
        error(() -> reports.file(CALLER, null, null, null, "SPAM", null), 400, "COM-400", "Invalid request");
        error(
                () -> reports.file(CALLER, CALLER, "DOOR_PHOTO", "studio", "SPAM", null),
                400,
                "MOD-009",
                "Invalid report subject");
        error(
                () -> reports.file(CALLER, null, "UNKNOWN", "studio", "SPAM", null),
                400,
                "MOD-009",
                "Invalid report subject");
    }

    @Test
    void unknownReceivingPreferenceKeepsMsg010() {
        var settings = new MessageSettingsService(mock(MessageSettingsTransactions.class, CALLS_REAL_METHODS));
        error(() -> settings.putForCaller(CALLER, "UNKNOWN"), 400, "MSG-010", "쪽지 요청이 올바르지 않아요");
    }

    private void error(ThrowingCallable action, int status, String code, String message) {
        var failure = catchThrowableOfType(AbstractException.class, action);
        assertThat(failure).isNotNull();
        var response = handler.handleApplication(failure);
        assertThat(response.getStatusCode().value()).isEqualTo(status);
        assertThat(response.getBody()).isEqualTo(new ErrorResponse(code, message, NOW));
    }
}
