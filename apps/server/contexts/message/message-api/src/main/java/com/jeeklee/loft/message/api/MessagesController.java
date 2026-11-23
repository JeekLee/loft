package com.jeeklee.loft.message.api;

import com.jeeklee.loft.message.application.service.*;
import com.jeeklee.loft.message.domain.model.common.UserId;
import com.jeeklee.loft.shared.exception.*;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = MessageFeature.PROPERTY, havingValue = "true")
public class MessagesController implements MessagesApi {
    private final MessageService messages;
    private final MessageQueries queries;
    private final MessageSettingsService settings;
    private final MessageReportService reports;
    private final HttpServletRequest request;

    public MessagesController(
            MessageService messages,
            MessageQueries queries,
            MessageSettingsService settings,
            MessageReportService reports,
            HttpServletRequest request) {
        this.reports = reports;
        this.messages = messages;
        this.queries = queries;
        this.settings = settings;
        this.request = request;
    }

    private UserId me() {
        var p = request.getUserPrincipal();
        if (p == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        return new UserId(UUID.fromString(p.getName()));
    }

    @Override
    public MessageResponses.Page conversations(@Nullable String before, @Nullable String limit) {
        return MessageResponses.Page.of(queries.conversations(me(), before, limit));
    }

    @Override
    public MessageResponses.ThreadView thread(String id, @Nullable String before, @Nullable String limit) {
        return MessageResponses.ThreadView.of(queries.thread(me(), id, before, limit));
    }

    @Override
    public MessageResponses.WithUser withUser(String userId) {
        return MessageResponses.WithUser.of(queries.withUser(me(), userId));
    }

    @Override
    public MessageResponses.Sent send(SendRequest body) {
        return MessageResponses.Sent.of(messages.send(me(), body.recipientId(), body.body(), body.clientId()));
    }

    @Override
    public MessageResponses.ReadResult read(String id, ReadRequest body) {
        return MessageResponses.ReadResult.of(messages.read(me(), id, body.upTo()));
    }

    @Override
    public MessageResponses.RecipientResponse recipient(@Nullable String handle) {
        return MessageResponses.RecipientResponse.of(queries.recipient(me(), handle));
    }

    @Override
    public Settings settings() {
        return new Settings(settings.get(me()).name());
    }

    @Override
    public Settings settings(Settings body) {
        return new Settings(settings.put(me(), body.receive()).name());
    }

    @Override
    public ReportFiled report(String id, ReportRequest body) {
        return new ReportFiled(reports.report(me(), id, body.reason(), body.detail()));
    }
}
