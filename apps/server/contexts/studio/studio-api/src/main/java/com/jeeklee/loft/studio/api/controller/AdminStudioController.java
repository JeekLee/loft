package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.studio.api.api.AdminStudioApi;
import com.jeeklee.loft.studio.api.request.ReasonRequest;
import com.jeeklee.loft.studio.api.response.AdminStudioApplicationResponse;
import com.jeeklee.loft.studio.api.response.AdminStudioResponse;
import com.jeeklee.loft.studio.api.response.ApproveResponse;
import com.jeeklee.loft.studio.application.service.StudioAdminQueries;
import com.jeeklee.loft.studio.application.service.StudioAllocationPresentationService;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@link AdminStudioApi}. The security chain has already checked the admin role (session and stored, KI-005). */
@RequireAuthority(Authority.ADMIN)
@RestController
@RequiredArgsConstructor
public class AdminStudioController implements AdminStudioApi {

    private final StudioAdminQueries studioAdminQueries;
    private final StudioAllocationPresentationService studioAllocationPresentationService;

    @Override
    public List<AdminStudioApplicationResponse> listStudioApplications() {
        return studioAdminQueries.pendingApplicationData().stream()
                .map(AdminStudioApplicationResponse::of)
                .toList();
    }

    @Override
    public ApproveResponse approveStudioApplication(@CurrentUserId String callerId, String id) {
        return ApproveResponse.of(studioAllocationPresentationService.approveApplication(id, callerId));
    }

    @Override
    public ResponseEntity<Void> rejectStudioApplication(
            @CurrentUserId String callerId, String id, ReasonRequest request) {
        studioAllocationPresentationService.rejectApplication(id, callerId, request.reason());
        return ResponseEntity.noContent().build();
    }

    @Override
    public List<AdminStudioResponse> listAdminStudios() {
        return studioAdminQueries.studioData().stream()
                .map(AdminStudioResponse::of)
                .toList();
    }

    @Override
    public ResponseEntity<Void> revokeStudio(@CurrentUserId String callerId, String id, ReasonRequest request) {
        studioAllocationPresentationService.revokeStudio(id, callerId, request.reason());
        return ResponseEntity.noContent().build();
    }
}
