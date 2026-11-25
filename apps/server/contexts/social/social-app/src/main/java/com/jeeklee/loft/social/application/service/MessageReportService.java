package com.jeeklee.loft.social.application.service;

import static com.jeeklee.loft.social.domain.exception.MessageErrorCode.*;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.social.application.dao.MessageDao;
import com.jeeklee.loft.social.application.port.MessageReports;
import com.jeeklee.loft.social.domain.model.common.UserId;
import com.jeeklee.loft.social.domain.model.message.Message;
import com.jeeklee.loft.social.domain.model.message.MessageId;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 신고 a received message (ruling R26). Only the participant who did not send it may report it; anyone else — the
 * sender, an outsider, a guessed id, a message past 90 days — gets the same 404, so no message's existence leaks.
 * Reporting only files the report: it blocks, deletes and reads nothing (the 차단 button does blocking).
 *
 * <p>Read-only on message rows (no lock, ADR-0030's lock order is not involved): a message deleted concurrently is
 * either reported from the snapshot taken here or 404s.
 */
@Service
@RequiredArgsConstructor
public class MessageReportService {

    @Transactional
    public String reportForCaller(
            String reporter, @Nullable String messageId, @Nullable String reason, @Nullable String detail) {
        return report(UserId.of(reporter), messageId, reason, detail);
    }

    private final MessageDao messageDao;
    private final MessageViews messageViews;
    private final MessageReports messageReports;

    /**
     * Files {@code reporter}'s report about message {@code messageId}.
     *
     * @return the new report's id
     * @throws com.jeeklee.loft.shared.exception.BadRequestException {@code MSG-010} malformed id or reason; moderation's
     *     {@code MOD-005}/{@code MOD-006} for the detail
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code MSG-011} not a message the caller received
     */
    @Transactional
    public String report(
            UserId reporter, @Nullable String messageId, @Nullable String reason, @Nullable String detail) {
        MessageId id = MessageId.parse(messageId).orElseThrow(() -> ExceptionCreator.create(INVALID_REQUEST));
        MessageReports.Reason why = Arrays.stream(MessageReports.Reason.values())
                .filter(r -> r.name().equals(reason))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(INVALID_REQUEST));
        Message message = messageDao
                .message(id)
                .filter(m -> m.createdAt().isAfter(messageViews.cutoff()))
                .filter(m -> !m.senderId().equals(reporter))
                .filter(m ->
                        messageDao.participant(m.conversationId(), reporter).isPresent())
                .orElseThrow(() -> ExceptionCreator.create(MESSAGE_NOT_FOUND));
        return messageReports.file(
                reporter,
                new MessageReports.Snapshot(
                        message.id(),
                        message.conversationId(),
                        message.senderId(),
                        message.body().value(),
                        message.createdAt()),
                why,
                detail);
    }
}
