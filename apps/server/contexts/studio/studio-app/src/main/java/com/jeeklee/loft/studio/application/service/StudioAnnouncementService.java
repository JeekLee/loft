package com.jeeklee.loft.studio.application.service;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.studio.application.event.StudioAnnouncementsChanged;
import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.application.repository.*;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.announcement.AnnouncementLimits;
import com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import com.jeeklee.loft.studio.domain.model.studio.Studio;
import com.jeeklee.loft.studio.domain.model.studio.StudioId;
import com.jeeklee.loft.studio.domain.model.studio.StudioKind;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class StudioAnnouncementService {
    public static Input input(
            @Nullable String title,
            @Nullable String body,
            @Nullable String start,
            @Nullable String end,
            boolean pinned) {
        if (title == null || body == null) throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_TEXT);
        if (start == null) throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_PERIOD);
        try {
            return new Input(title, body, LocalDate.parse(start), end == null ? null : LocalDate.parse(end), pinned);
        } catch (DateTimeException e) {
            throw ExceptionCreator.create(StudioErrorCode.INVALID_ANNOUNCEMENT_PERIOD, e);
        }
    }

    public static long version(@Nullable Long version) {
        if (version == null) throw ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_VERSION);
        return version;
    }

    public static UUID id(String id) {
        try {
            return UUID.fromString(id);
        } catch (IllegalArgumentException e) {
            throw ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_NOT_FOUND, e);
        }
    }

    private final StudioRepository studioRepository;
    private final StudioAnnouncementRepository studioAnnouncementRepository;
    private final StudioMembers studioMembers;
    private final StudioAnnouncementAudience studioAnnouncementAudience;
    private final ApplicationEventPublisher applicationEventPublisher;
    private final Clock clock;

    public record Input(
            String title,
            String body,
            LocalDate startDate,
            @Nullable LocalDate endDate,
            boolean pinned) {}

    public record Management(List<StudioAnnouncement> items, List<StudioAnnouncement> ended) {}

    public record Visitor(
            long revision,
            List<StudioAnnouncement> items,
            @Nullable Instant nextChangeAt) {}

    public record Summary(String studioId, String name, long activeCount) {}

    private static final Comparator<StudioAnnouncement> ORDER = Comparator.comparing(StudioAnnouncement::pinned)
            .reversed()
            .thenComparing(StudioAnnouncement::startsAt, Comparator.reverseOrder())
            .thenComparing(StudioAnnouncement::createdAt, Comparator.reverseOrder())
            .thenComparing(StudioAnnouncement::id);

    @Transactional(readOnly = true)
    public Management list(MemberId owner) {
        return management(owned(owner).id());
    }

    @Transactional(readOnly = true)
    public Management listAsAdmin(MemberId admin, StudioId id) {
        requireAdmin(admin);
        found(id);
        return management(id);
    }

    @Transactional
    public StudioAnnouncement create(MemberId owner, Input input) {
        return createIn(lockOwned(owner), input);
    }

    @Transactional
    public StudioAnnouncement createAsAdmin(MemberId admin, StudioId id, Input input) {
        requireAdmin(admin);
        return createIn(publicStudio(locked(id)), input);
    }

    @Transactional
    public StudioAnnouncement edit(MemberId owner, UUID id, Input input, long version) {
        return editIn(lockOwned(owner), id, input, version);
    }

    @Transactional
    public StudioAnnouncement editAsAdmin(MemberId admin, StudioId studio, UUID id, Input input, long version) {
        requireAdmin(admin);
        return editIn(publicStudio(locked(studio)), id, input, version);
    }

    @Transactional
    public StudioAnnouncement takeDown(MemberId owner, UUID id, long version) {
        return downIn(lockOwned(owner), id, version);
    }

    @Transactional
    public StudioAnnouncement takeDownAsAdmin(MemberId admin, StudioId studio, UUID id, long version) {
        requireAdmin(admin);
        return downIn(locked(studio), id, version);
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Visitor visitor(MemberId member, boolean sessionAdmin, StudioId id) {
        Studio studio = found(id);
        boolean manager = studio.active()
                && (studio.kind() == StudioKind.ALLOCATED
                        ? member.equals(studio.owner())
                        : sessionAdmin && studioMembers.isAdmin(member));
        if (!studio.active()) throw ExceptionCreator.create(CommonErrorCode.NOT_FOUND);
        if (!manager && !studioAnnouncementAudience.isInside(member, id))
            throw ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
        return activeContent(id);
    }

    /** Door visibility approved in M23 (ADR-0032); allocated active studios only. */
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Visitor easel(StudioId id) {
        Studio studio = found(id);
        if (!studio.active() || studio.kind() != StudioKind.ALLOCATED)
            throw ExceptionCreator.create(CommonErrorCode.NOT_FOUND);
        return activeContent(id);
    }

    private Visitor activeContent(StudioId id) {
        Instant now = clock.instant();
        List<StudioAnnouncement> all = studioAnnouncementRepository.findByStudio(id);
        List<StudioAnnouncement> active = all.stream()
                .filter(a -> a.state(now) == StudioAnnouncement.State.ACTIVE)
                .sorted(ORDER)
                .toList();
        @Nullable Instant next = null;
        for (StudioAnnouncement item : all) {
            if (item.state(now) == StudioAnnouncement.State.ENDED) continue;
            Instant start = item.startsAt();
            if (start.isAfter(now) && (next == null || start.isBefore(next))) next = start;
            Instant end = item.endsAt();
            if (end != null && end.isAfter(now) && (next == null || end.isBefore(next))) next = end;
        }
        return new Visitor(studioRepository.announcementsRevision(id), active, next);
    }

    @Transactional(readOnly = true)
    public List<Summary> summaries(MemberId admin) {
        requireAdmin(admin);
        Instant now = clock.instant();
        return studioRepository.findActive().stream()
                .filter(s -> s.kind() == StudioKind.PUBLIC)
                .map(s -> new Summary(
                        s.id().value(),
                        s.name().value(),
                        studioAnnouncementRepository.findByStudio(s.id()).stream()
                                .filter(a -> a.state(now) == StudioAnnouncement.State.ACTIVE)
                                .count()))
                .toList();
    }
    /** Allocation lifecycle cleanup joins the caller's transaction. */
    @Transactional
    public void clearForLifecycle(StudioId id) {
        locked(id);
        if (studioAnnouncementRepository.deleteByStudio(id) > 0) {
            studioRepository.bumpAnnouncementsRevision(id);
            applicationEventPublisher.publishEvent(new StudioAnnouncementsChanged(id));
        }
    }

    private Management management(StudioId id) {
        Instant now = clock.instant();
        Instant cutoff = now.minus(Duration.ofDays(30));
        var all = studioAnnouncementRepository.findByStudio(id);
        return new Management(
                all.stream()
                        .filter(a -> a.state(now) != StudioAnnouncement.State.ENDED)
                        .sorted(ORDER)
                        .toList(),
                all.stream()
                        .filter(a -> a.state(now) == StudioAnnouncement.State.ENDED)
                        .filter(a -> !Objects.requireNonNull(a.endedAt()).isBefore(cutoff))
                        .sorted(Comparator.comparing((StudioAnnouncement a) -> Objects.requireNonNull(a.endedAt()))
                                .reversed())
                        .toList());
    }

    private StudioAnnouncement createIn(Studio studio, Input input) {
        Instant now = clock.instant();
        var item = StudioAnnouncement.create(
                UUID.randomUUID(),
                studio.id(),
                input.title(),
                input.body(),
                input.startDate(),
                input.endDate(),
                input.pinned(),
                now);
        return save(studio, item, now);
    }

    private StudioAnnouncement editIn(Studio studio, UUID id, Input input, long version) {
        Instant now = clock.instant();
        var item = item(studio.id(), id)
                .edit(input.title(), input.body(), input.startDate(), input.endDate(), input.pinned(), version, now);
        return save(studio, item, now);
    }

    private StudioAnnouncement downIn(Studio studio, UUID id, long version) {
        Instant now = clock.instant();
        return save(studio, item(studio.id(), id).takeDown(version, now), now);
    }

    private StudioAnnouncement item(StudioId studio, UUID id) {
        return studioAnnouncementRepository.findByStudio(studio).stream()
                .filter(a -> a.id().equals(id))
                .findFirst()
                .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_NOT_FOUND));
    }

    private StudioAnnouncement save(Studio studio, StudioAnnouncement item, Instant now) {
        AnnouncementLimits.check(studioAnnouncementRepository.findByStudio(studio.id()), item, now);
        StudioAnnouncement saved = studioAnnouncementRepository.save(item);
        studioRepository.bumpAnnouncementsRevision(studio.id());
        applicationEventPublisher.publishEvent(new StudioAnnouncementsChanged(studio.id()));
        return saved;
    }

    private Studio owned(MemberId member) {
        return studioRepository
                .findActiveByOwner(member)
                .filter(s -> s.active() && s.kind() == StudioKind.ALLOCATED && member.equals(s.owner()))
                .orElseThrow(() -> ExceptionCreator.create(StudioErrorCode.NOT_STUDIO_OWNER));
    }

    private Studio lockOwned(MemberId member) {
        Studio studio = locked(owned(member).id());
        if (!studio.active() || studio.kind() != StudioKind.ALLOCATED || !member.equals(studio.owner()))
            throw ExceptionCreator.create(StudioErrorCode.NOT_STUDIO_OWNER);
        return studio;
    }

    private Studio found(StudioId id) {
        return studioRepository.findById(id).orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
    }

    private Studio locked(StudioId id) {
        return studioRepository.lockById(id).orElseThrow(() -> ExceptionCreator.create(CommonErrorCode.NOT_FOUND));
    }

    private Studio publicStudio(Studio studio) {
        if (studio.kind() != StudioKind.PUBLIC) throw ExceptionCreator.create(StudioErrorCode.ANNOUNCEMENT_PUBLIC_ONLY);
        if (!studio.active()) throw ExceptionCreator.create(StudioErrorCode.INVALID_STATE);
        return studio;
    }

    private void requireAdmin(MemberId member) {
        if (!studioMembers.isAdmin(member)) throw ExceptionCreator.create(CommonErrorCode.FORBIDDEN);
    }
}
