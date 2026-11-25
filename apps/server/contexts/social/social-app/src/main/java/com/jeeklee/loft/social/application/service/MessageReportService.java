package com.jeeklee.loft.social.application.service;

import com.jeeklee.loft.social.domain.model.common.UserId;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

/** Converts adapter inputs before crossing the proxied transaction boundary (ADR-0038). */
@Service
@RequiredArgsConstructor
public class MessageReportService {
    private final MessageReportTransactions messageReportTransactions;

    public String reportForCaller(
            String reporter, @Nullable String messageId, @Nullable String reason, @Nullable String detail) {
        return report(UserId.of(reporter), messageId, reason, detail);
    }

    public String report(
            UserId reporter, @Nullable String messageId, @Nullable String reason, @Nullable String detail) {
        return messageReportTransactions.report(reporter, messageId, reason, detail);
    }
}
