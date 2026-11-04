package com.jeeklee.loft.playback.api;

import com.jeeklee.loft.playback.application.service.Actor;
import com.jeeklee.loft.playback.application.service.PlaybackActors;
import com.jeeklee.loft.playback.domain.model.MemberId;
import com.jeeklee.loft.shared.exception.AbstractException;
import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import jakarta.servlet.http.HttpServletRequest;
import java.security.Principal;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * The caller of the current request as playback's use cases see them: the principal name is the identity
 * {@code UserId} value (ADR-0009), the session's {@code ROLE_ADMIN} and the stored role decide admin together
 * ({@link PlaybackActors}).
 */
@Component
@PlaybackFeature
public class CurrentActor {

    private static final String ADMIN_ROLE = "ADMIN";

    private final PlaybackActors actors;

    public CurrentActor(PlaybackActors actors) {
        this.actors = actors;
    }

    /** {@code COM-401} without a signed-in user (the security chain normally answers first). */
    Actor get() {
        HttpServletRequest request =
                ((ServletRequestAttributes) RequestContextHolder.currentRequestAttributes()).getRequest();
        Principal principal = request.getUserPrincipal();
        if (principal == null) {
            throw unauthenticated();
        }
        MemberId id;
        try {
            id = new MemberId(principal.getName());
        } catch (IllegalArgumentException e) {
            throw unauthenticated();
        }
        return actors.actor(id, request.isUserInRole(ADMIN_ROLE));
    }

    private static AbstractException unauthenticated() {
        return ExceptionCreator.create(CommonErrorCode.UNAUTHENTICATED);
    }
}
