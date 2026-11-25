package com.jeeklee.loft.studio.api.controller;

import static com.jeeklee.loft.studio.api.controller.StudioIds.member;

import com.jeeklee.loft.studio.api.api.AdminStudioApi;
import com.jeeklee.loft.studio.api.request.ReasonRequest;
import com.jeeklee.loft.studio.api.response.AdminStudioApplicationResponse;
import com.jeeklee.loft.studio.api.response.AdminStudioResponse;
import com.jeeklee.loft.studio.api.response.ApproveResponse;
import com.jeeklee.loft.studio.application.service.StudioAdminQueries;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import java.security.Principal;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@link AdminStudioApi}. The security chain has already checked the admin role (session and stored, KI-005). */
@RestController
@RequiredArgsConstructor
public class AdminStudioController implements AdminStudioApi {

    private final StudioAdminQueries studioAdminQueries;
    private final StudioAllocationService studioAllocationService;

    @Override
    public List<AdminStudioApplicationResponse> listStudioApplications() {
        return studioAdminQueries.pendingApplications().stream()
                .map(AdminStudioApplicationResponse::of)
                .toList();
    }

    @Override
    public ApproveResponse approveStudioApplication(Principal principal, String id) {
        return ApproveResponse.of(studioAllocationService.approve(StudioIds.application(id), member(principal)));
    }

    @Override
    public ResponseEntity<Void> rejectStudioApplication(Principal principal, String id, ReasonRequest request) {
        studioAllocationService.reject(StudioIds.application(id), member(principal), request.reason());
        return ResponseEntity.noContent().build();
    }

    @Override
    public List<AdminStudioResponse> listAdminStudios() {
        return studioAdminQueries.studios().stream()
                .map(AdminStudioResponse::of)
                .toList();
    }

    @Override
    public ResponseEntity<Void> revokeStudio(Principal principal, String id, ReasonRequest request) {
        studioAllocationService.revoke(StudioIds.studio(id), member(principal), request.reason());
        return ResponseEntity.noContent().build();
    }
}
