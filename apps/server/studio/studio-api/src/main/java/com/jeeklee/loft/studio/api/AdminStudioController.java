package com.jeeklee.loft.studio.api;

import static com.jeeklee.loft.studio.api.StudioIds.member;

import com.jeeklee.loft.studio.api.request.ReasonRequest;
import com.jeeklee.loft.studio.api.response.AdminStudioApplicationResponse;
import com.jeeklee.loft.studio.api.response.AdminStudioResponse;
import com.jeeklee.loft.studio.api.response.ApproveResponse;
import com.jeeklee.loft.studio.application.service.StudioAdminQueries;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import java.security.Principal;
import java.util.List;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@link AdminStudioApi}. The security chain has already checked the admin role (session and stored, KI-005). */
@RestController
@StudioFeature
public class AdminStudioController implements AdminStudioApi {

    private final StudioAdminQueries queries;
    private final StudioAllocationService allocation;

    public AdminStudioController(StudioAdminQueries queries, StudioAllocationService allocation) {
        this.queries = queries;
        this.allocation = allocation;
    }

    @Override
    public List<AdminStudioApplicationResponse> listStudioApplications() {
        return queries.pendingApplications().stream()
                .map(AdminStudioApplicationResponse::of)
                .toList();
    }

    @Override
    public ApproveResponse approveStudioApplication(Principal principal, String id) {
        return ApproveResponse.of(allocation.approve(StudioIds.application(id), member(principal)));
    }

    @Override
    public ResponseEntity<Void> rejectStudioApplication(Principal principal, String id, ReasonRequest request) {
        allocation.reject(StudioIds.application(id), member(principal), request.reason());
        return ResponseEntity.noContent().build();
    }

    @Override
    public List<AdminStudioResponse> listAdminStudios() {
        return queries.studios().stream().map(AdminStudioResponse::of).toList();
    }

    @Override
    public ResponseEntity<Void> revokeStudio(Principal principal, String id, ReasonRequest request) {
        allocation.revoke(StudioIds.studio(id), member(principal), request.reason());
        return ResponseEntity.noContent().build();
    }
}
