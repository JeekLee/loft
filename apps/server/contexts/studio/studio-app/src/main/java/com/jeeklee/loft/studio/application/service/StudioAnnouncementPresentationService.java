package com.jeeklee.loft.studio.application.service;

import static com.jeeklee.loft.studio.application.service.StudioAnnouncementService.*;

import com.jeeklee.loft.shared.exception.*;
import com.jeeklee.loft.studio.application.dto.AnnouncementData;
import com.jeeklee.loft.studio.application.dto.AnnouncementForm;
import com.jeeklee.loft.studio.application.port.*;
import com.jeeklee.loft.studio.application.repository.*;
import com.jeeklee.loft.studio.application.service.StudioAnnouncementService.*;
import com.jeeklee.loft.studio.domain.model.announcement.StudioAnnouncement;
import java.time.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
@RequiredArgsConstructor
public class StudioAnnouncementPresentationService {
    private final StudioAnnouncementService studioAnnouncementService;
    private final Clock clock;

    public record ManagementData(List<AnnouncementData> items, List<AnnouncementData> ended) {}

    public record VisitorData(
            long revision,
            List<AnnouncementData> items,
            @Nullable Instant nextChangeAt) {}

    private AnnouncementData data(StudioAnnouncement a) {
        return AnnouncementData.of(a, clock);
    }

    private ManagementData data(Management m) {
        return new ManagementData(
                m.items().stream().map(this::data).toList(),
                m.ended().stream().map(this::data).toList());
    }

    private VisitorData data(Visitor v) {
        return new VisitorData(v.revision(), v.items().stream().map(this::data).toList(), v.nextChangeAt());
    }

    public ManagementData listAnnouncements(String owner) {
        return data(studioAnnouncementService.list(StudioIds.member(owner)));
    }

    public ManagementData listAdminAnnouncements(String admin, String studio) {
        return data(studioAnnouncementService.listAsAdmin(StudioIds.member(admin), StudioIds.studio(studio)));
    }

    public AnnouncementData createAnnouncement(String owner, AnnouncementForm form) {
        var member = StudioIds.member(owner);
        var input = input(form.title(), form.body(), form.startDate(), form.endDate(), form.pinned());
        return data(studioAnnouncementService.create(member, input));
    }

    public AnnouncementData createAdminAnnouncement(String admin, String studio, AnnouncementForm form) {
        var member = StudioIds.member(admin);
        var studioId = StudioIds.studio(studio);
        var input = input(form.title(), form.body(), form.startDate(), form.endDate(), form.pinned());
        return data(studioAnnouncementService.createAsAdmin(member, studioId, input));
    }

    public AnnouncementData editAnnouncement(
            String owner, String rawId, AnnouncementForm form, @Nullable Long rawVersion) {
        var member = StudioIds.member(owner);
        var announcementId = id(rawId);
        var input = input(form.title(), form.body(), form.startDate(), form.endDate(), form.pinned());
        var version = version(rawVersion);
        return data(studioAnnouncementService.edit(member, announcementId, input, version));
    }

    public AnnouncementData editAdminAnnouncement(
            String admin, String studio, String rawId, AnnouncementForm form, @Nullable Long rawVersion) {
        var member = StudioIds.member(admin);
        var studioId = StudioIds.studio(studio);
        var announcementId = id(rawId);
        var input = input(form.title(), form.body(), form.startDate(), form.endDate(), form.pinned());
        var version = version(rawVersion);
        return data(studioAnnouncementService.editAsAdmin(member, studioId, announcementId, input, version));
    }

    public AnnouncementData takeDownAnnouncement(String owner, String rawId, @Nullable Long rawVersion) {
        var member = StudioIds.member(owner);
        var announcementId = id(rawId);
        var version = version(rawVersion);
        return data(studioAnnouncementService.takeDown(member, announcementId, version));
    }

    public AnnouncementData takeDownAdminAnnouncement(
            String admin, String studio, String rawId, @Nullable Long rawVersion) {
        var member = StudioIds.member(admin);
        var studioId = StudioIds.studio(studio);
        var announcementId = id(rawId);
        var version = version(rawVersion);
        return data(studioAnnouncementService.takeDownAsAdmin(member, studioId, announcementId, version));
    }

    public VisitorData visibleAnnouncements(String member, boolean admin, String studio) {
        return data(studioAnnouncementService.visitor(StudioIds.member(member), admin, StudioIds.studio(studio)));
    }

    public List<Summary> announcementSummaries(String admin) {
        return studioAnnouncementService.summaries(StudioIds.member(admin));
    }
}
