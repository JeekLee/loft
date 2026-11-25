package com.jeeklee.loft.social.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.social.api.api.MessagesApi;
import com.jeeklee.loft.social.api.response.MessageResponses;
import com.jeeklee.loft.social.application.service.*;
import com.jeeklee.loft.social.domain.model.common.UserId;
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

    private UserId me(String callerId) {
        return new UserId(UUID.fromString(callerId));
    }

    @Override
    public MessageResponses.Page conversations(
            @CurrentUserId String callerId, @Nullable String before, @Nullable String limit) {
        return MessageResponses.Page.of(messageQueries.conversations(me(callerId), before, limit));
    }

    @Override
    public MessageResponses.ThreadView thread(
            @CurrentUserId String callerId, String id, @Nullable String before, @Nullable String limit) {
        return MessageResponses.ThreadView.of(messageQueries.thread(me(callerId), id, before, limit));
    }

    @Override
    public MessageResponses.WithUser withUser(@CurrentUserId String callerId, String userId) {
        return MessageResponses.WithUser.of(messageQueries.withUser(me(callerId), userId));
    }

    @Override
    public MessageResponses.Sent send(@CurrentUserId String callerId, SendRequest body) {
        return MessageResponses.Sent.of(
                messageService.send(me(callerId), body.recipientId(), body.body(), body.clientId()));
    }

    @Override
    public MessageResponses.ReadResult read(@CurrentUserId String callerId, String id, ReadRequest body) {
        return MessageResponses.ReadResult.of(messageService.read(me(callerId), id, body.upTo()));
    }

    @Override
    public MessageResponses.RecipientResponse recipient(@CurrentUserId String callerId, @Nullable String handle) {
        return MessageResponses.RecipientResponse.of(messageQueries.recipient(me(callerId), handle));
    }

    @Override
    public Settings settings(@CurrentUserId String callerId) {
        return new Settings(messageSettingsService.get(me(callerId)).name());
    }

    @Override
    public Settings settings(@CurrentUserId String callerId, Settings body) {
        return new Settings(
                messageSettingsService.put(me(callerId), body.receive()).name());
    }

    @Override
    public ReportFiled report(@CurrentUserId String callerId, String id, ReportRequest body) {
        return new ReportFiled(messageReportService.report(me(callerId), id, body.reason(), body.detail()));
    }
}
