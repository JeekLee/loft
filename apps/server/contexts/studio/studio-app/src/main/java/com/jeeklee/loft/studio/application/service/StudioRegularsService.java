package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.dto.*;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.application.repository.StudioRegularsRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class StudioRegularsService {
    public static final int MAX_REGULARS = com.jeeklee.loft.studio.domain.model.regulars.StudioRegulars.MAX;

    private final StudioRegularsRepository studioRegularsRepository;
    private final StudioQueries studioQueries;
    private final StudioMembers studioMembers;
    private final Clock clock;

    @Transactional(readOnly = true)
    public boolean isRegular(StudioId studio, MemberId member) {
        return studioRegularsRepository.find(studio).members().containsKey(member)
                && studioMembers.namesOf(List.of(member)).containsKey(member);
    }

    @Transactional(readOnly = true)
    public List<Regular> regularsOf(StudioId studio) {
        var found = studioRegularsRepository.find(studio);
        var names = studioMembers.namesOf(found.members().keySet());
        return found.members().entrySet().stream()
                .filter(e -> names.containsKey(e.getKey()))
                .map(e -> {
                    var name = java.util.Objects.requireNonNull(names.get(e.getKey()));
                    return new Regular(e.getKey().value(), name.name(), name.tag(), e.getValue());
                })
                .sorted(java.util.Comparator.comparing(Regular::addedAt).thenComparing(Regular::userId))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<Regular> mine(MemberId owner) {
        return regularsOf(owned(owner));
    }

    @Transactional
    public List<Regular> add(MemberId owner, @Nullable String nickname, @Nullable String userId) {
        var id = owned(owner);
        var current = purgeDeleted(studioRegularsRepository.lock(id));
        if (!owned(owner).equals(id)) throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        if ((nickname == null) == (userId == null)) throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
        MemberId target;
        if (nickname != null) {
            String normalized = Normalizer.normalize(nickname, Normalizer.Form.NFC);
            int hash = normalized.lastIndexOf('#');
            if (hash <= 0 || !normalized.substring(hash + 1).matches("[0-9]{4}"))
                throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
            target = studioMembers
                    .findExactNickname(normalized.substring(0, hash), normalized.substring(hash + 1))
                    .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.REGULAR_NOT_FOUND));
        } else {
            try {
                target = new MemberId(java.util.Objects.requireNonNull(userId));
            } catch (IllegalArgumentException ex) {
                throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
            }
            if (!studioMembers.namesOf(List.of(target)).containsKey(target))
                throw ExceptionCreator.create(StudioErrorCode.REGULAR_NOT_FOUND);
        }
        var updated = current.add(owner, target, clock.instant());
        studioRegularsRepository.insert(
                id, target, java.util.Objects.requireNonNull(updated.members().get(target)));
        return regularsOf(id);
    }

    @Transactional
    public void remove(MemberId owner, MemberId member) {
        var id = owned(owner);
        purgeDeleted(studioRegularsRepository.lock(id));
        if (!owned(owner).equals(id)) throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        studioRegularsRepository.remove(id, member);
    }

    @Transactional
    public void deleteStudio(StudioId studio) {
        studioRegularsRepository.deleteStudio(studio);
    }

    @Transactional
    public void deleteMember(MemberId member) {
        studioRegularsRepository.deleteMember(member);
    }

    /** Account cleanup may race an insert, so inert rows never participate in the cap and are purged on writes. */
    private StudioRegulars purgeDeleted(StudioRegulars stored) {
        var existing = studioMembers.namesOf(stored.members().keySet());
        var live = stored;
        for (MemberId member : stored.members().keySet()) {
            if (!existing.containsKey(member)) {
                studioRegularsRepository.remove(stored.studioId(), member);
                live = live.remove(member);
            }
        }
        return live;
    }

    private StudioId owned(MemberId owner) {
        var studio = studioQueries.ownedActive(owner).orElse(null);
        if (studio == null || studio.kind() != StudioKind.ALLOCATED)
            throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        return studio.studioId();
    }

    public record Regular(String userId, String name, String tag, Instant addedAt) {}
}
