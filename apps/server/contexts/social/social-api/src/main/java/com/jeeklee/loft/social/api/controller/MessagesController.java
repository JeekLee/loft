package com.jeeklee.loft.social.api.controller;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.social.api.api.MessagesApi;
import com.jeeklee.loft.social.api.response.MessageResponses;
import com.jeeklee.loft.social.application.service.*;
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

    @Override
    public MessageResponses.Page conversations(
            @CurrentUserId String callerId, @Nullable String before, @Nullable String limit) {
        return MessageResponses.Page.of(messageQueries.conversationsForCaller(callerId, before, limit));
    }

    @Override
    public MessageResponses.ThreadView thread(
            @CurrentUserId String callerId, String id, @Nullable String before, @Nullable String limit) {
        return MessageResponses.ThreadView.of(messageQueries.threadForCaller(callerId, id, before, limit));
    }

    @Override
    public MessageResponses.WithUser withUser(@CurrentUserId String callerId, String userId) {
        return MessageResponses.WithUser.of(messageQueries.withUserForCaller(callerId, userId));
    }

    @Override
    public MessageResponses.Sent send(@CurrentUserId String callerId, SendRequest body) {
        return MessageResponses.Sent.of(
                messageService.sendForCaller(callerId, body.recipientId(), body.body(), body.clientId()));
    }

    @Override
    public MessageResponses.ReadResult read(@CurrentUserId String callerId, String id, ReadRequest body) {
        return MessageResponses.ReadResult.of(messageService.readForCaller(callerId, id, body.upTo()));
    }

    @Override
    public MessageResponses.RecipientResponse recipient(@CurrentUserId String callerId, @Nullable String handle) {
        return MessageResponses.RecipientResponse.of(messageQueries.recipientForCaller(callerId, handle));
    }

    @Override
    public Settings settings(@CurrentUserId String callerId) {
        return new Settings(messageSettingsService.getForCaller(callerId));
    }

    @Override
    public Settings settings(@CurrentUserId String callerId, Settings body) {
        return new Settings(messageSettingsService.putForCaller(callerId, body.receive()));
    }

    @Override
    public ReportFiled report(@CurrentUserId String callerId, String id, ReportRequest body) {
        return new ReportFiled(messageReportService.reportForCaller(callerId, id, body.reason(), body.detail()));
    }
}
