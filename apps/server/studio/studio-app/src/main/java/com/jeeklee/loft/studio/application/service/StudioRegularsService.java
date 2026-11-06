package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.application.port.StudioMembers;
import com.jeeklee.loft.studio.application.repository.StudioRegularsRepository;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.*;
import java.text.Normalizer;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class StudioRegularsService {
    private final StudioRegularsRepository regulars;
    private final StudioQueries studios;
    private final StudioMembers members;
    private final Clock clock;

    public StudioRegularsService(
            StudioRegularsRepository regulars, StudioQueries studios, StudioMembers members, Clock clock) {
        this.regulars = regulars;
        this.studios = studios;
        this.members = members;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public boolean isRegular(StudioId studio, MemberId member) {
        return regulars.find(studio).members().containsKey(member);
    }

    @Transactional(readOnly = true)
    public List<Regular> regularsOf(StudioId studio) {
        var found = regulars.find(studio);
        var names = members.namesOf(found.members().keySet());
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
        var current = regulars.lock(id);
        if (!owned(owner).equals(id)) throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        if ((nickname == null) == (userId == null)) throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
        MemberId target;
        if (nickname != null) {
            String normalized = Normalizer.normalize(nickname, Normalizer.Form.NFC);
            int hash = normalized.lastIndexOf('#');
            if (hash <= 0 || !normalized.substring(hash + 1).matches("[0-9]{4}"))
                throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
            target = members.findExactNickname(normalized.substring(0, hash), normalized.substring(hash + 1))
                    .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.REGULAR_NOT_FOUND));
        } else {
            try {
                target = new MemberId(java.util.Objects.requireNonNull(userId));
            } catch (IllegalArgumentException ex) {
                throw ExceptionCreator.create(StudioErrorCode.INVALID_REGULAR);
            }
            if (!members.namesOf(List.of(target)).containsKey(target))
                throw ExceptionCreator.create(StudioErrorCode.REGULAR_NOT_FOUND);
        }
        regulars.save(current.add(owner, target, clock.instant()));
        return regularsOf(id);
    }

    @Transactional
    public void remove(MemberId owner, MemberId member) {
        var id = owned(owner);
        var current = regulars.lock(id);
        if (!owned(owner).equals(id)) throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        regulars.save(current.remove(member));
    }

    @Transactional
    public void deleteMember(MemberId member) {
        regulars.deleteMember(member);
    }

    private StudioId owned(MemberId owner) {
        var studio = studios.ownedActive(owner).orElse(null);
        if (studio == null || studio.kind() != StudioKind.ALLOCATED)
            throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        return studio.studioId();
    }

    public record Regular(String userId, String name, String tag, Instant addedAt) {}
}
