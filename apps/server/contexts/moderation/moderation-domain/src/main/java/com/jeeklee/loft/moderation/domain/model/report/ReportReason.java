package com.jeeklee.loft.moderation.domain.model.report;

/** Why someone was reported (ruling R12). Stored by name. */
public enum ReportReason {
    /** 괴롭힘·욕설 */
    HARASSMENT,
    /** 성적인 내용 */
    SEXUAL,
    /** 스팸·광고 */
    SPAM,
    /** 기타: needs a detail */
    OTHER
}
