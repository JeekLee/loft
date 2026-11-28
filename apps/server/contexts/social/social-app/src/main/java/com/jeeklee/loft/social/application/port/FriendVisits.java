package com.jeeklee.loft.social.application.port;

import com.jeeklee.loft.social.domain.model.common.UserId;

public interface FriendVisits {
    Result studioToVisit(UserId me, UserId friendId);

    sealed interface Result permits Studio, Refused {}

    record Studio(String studioId) implements Result {}

    enum Refusal {
        NOT_FRIEND(com.jeeklee.loft.social.domain.exception.SocialErrorCode.RELATION_NOT_FOUND),
        NO_STUDIO(com.jeeklee.loft.social.domain.exception.SocialErrorCode.NO_STUDIO);
        private final com.jeeklee.loft.social.domain.exception.SocialErrorCode errorCode;

        Refusal(com.jeeklee.loft.social.domain.exception.SocialErrorCode errorCode) {
            this.errorCode = errorCode;
        }

        public String type() {
            return errorCode.getType().name();
        }

        public String code() {
            return errorCode.getCode();
        }

        public String message() {
            return errorCode.getMessage();
        }

        public com.jeeklee.loft.social.domain.exception.SocialErrorCode errorCode() {
            return errorCode;
        }
    }

    record Refused(Refusal reason) implements Result {}
}
