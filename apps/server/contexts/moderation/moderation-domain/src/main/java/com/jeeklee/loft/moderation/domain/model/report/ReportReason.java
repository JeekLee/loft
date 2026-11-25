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
    OTHER;

    public static ReportReason of(String value) {
        String normalized = value.trim();
        for (ReportReason reason : values()) {
            if (reason.name().equals(normalized)) return reason;
        }
        if (!normalized.isEmpty()
                && normalized.charAt(0) >= '0'
                && normalized.charAt(0) <= '9'
                && (normalized.charAt(0) != '0' || normalized.length() == 1)) {
            int ordinal = Integer.parseInt(normalized);
            if (ordinal < values().length) return values()[ordinal];
        }
        throw new IllegalArgumentException("Unknown report reason");
    }
}
