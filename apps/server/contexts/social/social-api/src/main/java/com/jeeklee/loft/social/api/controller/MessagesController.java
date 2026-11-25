package com.jeeklee.loft.social.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.social.api.api.MessagesApi;
import com.jeeklee.loft.social.api.response.MessageResponses;
import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class MessagesController implements MessagesApi {
    private final MessageService messageService;
    private final MessageQueries messageQueries;
    private final MessageSettingsService messageSettingsService;
    private final MessageReportService messageReportService;
    private final HttpServletRequest httpServletRequest;

    private UserId me() {
        var p = httpServletRequest.getUserPrincipal();
        if (p == null) throw ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
        return new UserId(UUID.fromString(p.getName()));
    }

    @Override
    public MessageResponses.Page conversations(@Nullable String before, @Nullable String limit) {
        return MessageResponses.Page.of(messageQueries.conversations(me(), before, limit));
    }

    @Override
    public MessageResponses.ThreadView thread(String id, @Nullable String before, @Nullable String limit) {
        return MessageResponses.ThreadView.of(messageQueries.thread(me(), id, before, limit));
    }

    @Override
    public MessageResponses.WithUser withUser(String userId) {
        return MessageResponses.WithUser.of(messageQueries.withUser(me(), userId));
    }

    @Override
    public MessageResponses.Sent send(SendRequest body) {
        return MessageResponses.Sent.of(messageService.send(me(), body.recipientId(), body.body(), body.clientId()));
    }

    @Override
    public MessageResponses.ReadResult read(String id, ReadRequest body) {
        return MessageResponses.ReadResult.of(messageService.read(me(), id, body.upTo()));
    }

    @Override
    public MessageResponses.RecipientResponse recipient(@Nullable String handle) {
        return MessageResponses.RecipientResponse.of(messageQueries.recipient(me(), handle));
    }

    @Override
    public Settings settings() {
        return new Settings(messageSettingsService.get(me()).name());
    }

    @Override
    public Settings settings(Settings body) {
        return new Settings(messageSettingsService.put(me(), body.receive()).name());
    }

    @Override
    public ReportFiled report(String id, ReportRequest body) {
        return new ReportFiled(messageReportService.report(me(), id, body.reason(), body.detail()));
    }
}
