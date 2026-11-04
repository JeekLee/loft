package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.domain.model.ApplicationId;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.NoticeId;
import com.jeeklee.loft.studio.domain.model.StudioId;
import java.security.Principal;
import java.util.function.Function;

/** Path ids and the caller: a malformed path id names nothing, so it is 404 {@code COM-404} like an unknown one. */
final class StudioIds {

    private StudioIds() {}

    /** The caller: the principal name is the identity {@code UserId} value (ADR-0009). */
    static MemberId member(Principal principal) {
        return new MemberId(principal.getName());
    }

    static ApplicationId application(String raw) {
        return parse(raw, ApplicationId::new);
    }

    static StudioId studio(String raw) {
        return parse(raw, StudioId::new);
    }

    static NoticeId notice(String raw) {
        return parse(raw, NoticeId::new);
    }

    private static <T> T parse(String raw, Function<String, T> constructor) {
        try {
            return constructor.apply(raw);
        } catch (IllegalArgumentException e) {
            throw notFound();
        }
    }

    private static AbstractException notFound() {
        return ExceptionCreator.create(CommonErrorCode.NOT_FOUND);
    }
}
