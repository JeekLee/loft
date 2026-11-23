package com.jeeklee.loft.identity.application.service;

import com.jeeklee.loft.identity.application.event.AvatarChangedEvent;
import com.jeeklee.loft.identity.application.port.AvatarCatalog;
import com.jeeklee.loft.identity.application.repository.UserRepository;
import com.jeeklee.loft.identity.domain.exception.IdentityErrorCode;
import com.jeeklee.loft.identity.domain.model.user.AvatarAppearance;
import com.jeeklee.loft.identity.domain.model.user.AvatarAxis;
import com.jeeklee.loft.identity.domain.model.user.User;
import com.jeeklee.loft.identity.domain.model.user.UserId;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import java.util.Optional;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

/**
 * Sets a user's avatar look (onboarding step 2 and later changes) against the {@link AvatarCatalog}, and reads looks
 * back resolved against the current manifest.
 *
 * <p>Deliberately not {@code @Transactional}, like {@link NicknameService}: the repository's save commits on its own,
 * so the event published right after it is published after commit.
 */
@Service
public class AvatarService {

    private final UserRepository users;
    private final AvatarCatalog catalog;
    private final ApplicationEventPublisher events;

    public AvatarService(UserRepository users, AvatarCatalog catalog, ApplicationEventPublisher events) {
        this.users = users;
        this.catalog = catalog;
        this.events = events;
    }

    /**
     * Validates every id against the manifest and saves the look. When it differs from the stored one, publishes
     * {@link AvatarChangedEvent} once, after the save committed; the same look again is neither saved nor announced.
     *
     * @throws com.jeeklee.loft.shared.exception.AbstractException {@code IDN-006} when an id is not an option of its
     *     axis, {@code IDN-005} for an unknown user, {@code COM-409} when the account changed concurrently
     */
    public User set(UserId userId, AvatarAppearance appearance) {
        for (AvatarAxis axis : AvatarAxis.values()) {
            if (!catalog.hasOption(axis, appearance.option(axis))) {
                throw ExceptionCreator.create(IdentityErrorCode.UNKNOWN_AVATAR_OPTION);
            }
        }
        User user = users.findById(userId).orElseThrow(() -> ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND));
        if (user.avatar().equals(Optional.of(appearance))) {
            return user;
        }
        User saved = users.save(user.changeAvatar(appearance));
        // The save above committed its own transaction (no surrounding one), so this is after commit.
        events.publishEvent(new AvatarChangedEvent(userId, appearance));
        return saved;
    }

    /** The manifest's default look (every id valid). */
    public AvatarAppearance defaultAppearance() {
        return catalog.defaultAppearance();
    }

    /**
     * {@code stored} as the current manifest can draw it: an id the manifest no longer has is replaced, per axis, by
     * the manifest default's id on that axis (RF5, ruling R11). Never fails on stale data.
     */
    public AvatarAppearance resolve(AvatarAppearance stored) {
        AvatarAppearance defaults = catalog.defaultAppearance();
        AvatarAppearance resolved = stored;
        for (AvatarAxis axis : AvatarAxis.values()) {
            if (!catalog.hasOption(axis, stored.option(axis))) {
                resolved = resolved.withOption(axis, defaults.option(axis));
            }
        }
        return resolved;
    }

    /**
     * The user's look {@linkplain #resolve resolved} against the current manifest; empty before the avatar step.
     *
     * @throws com.jeeklee.loft.shared.exception.NotFoundException {@code IDN-005} for an unknown user
     */
    public Optional<AvatarAppearance> appearanceOf(UserId userId) {
        User user = users.findById(userId).orElseThrow(() -> ExceptionCreator.create(IdentityErrorCode.USER_NOT_FOUND));
        return user.avatar().map(this::resolve);
    }
}
