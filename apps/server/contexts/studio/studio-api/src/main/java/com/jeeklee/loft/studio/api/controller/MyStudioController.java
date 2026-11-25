package com.jeeklee.loft.studio.api.controller;

import static com.jeeklee.loft.studio.api.controller.StudioIds.member;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.studio.api.api.MyStudioApi;
import com.jeeklee.loft.studio.api.request.StudioApplicationRequest;
import com.jeeklee.loft.studio.api.request.StudioLockRequest;
import com.jeeklee.loft.studio.api.request.StudioNameRequest;
import com.jeeklee.loft.studio.api.response.ApplicationCreatedResponse;
import com.jeeklee.loft.studio.api.response.MyStudioApplicationResponse;
import com.jeeklee.loft.studio.api.response.MyStudioResponse;
import com.jeeklee.loft.studio.api.response.MyStudioStateResponse;
import com.jeeklee.loft.studio.application.dto.MyStudio;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.domain.model.application.StudioApplication;
import com.jeeklee.loft.studio.domain.model.common.MemberId;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@link MyStudioApi}: the viewer (callerId name = identity {@code UserId}) acting on their own studio. */
@RestController
@RequiredArgsConstructor
public class MyStudioController implements MyStudioApi {

    private final StudioQueries studioQueries;
    private final StudioApplicationService studioApplicationService;
    private final StudioAllocationService studioAllocationService;

    @Override
    public MyStudioStateResponse getMyStudio(@CurrentUserId String callerId) {
        MemberId viewer = member(callerId);
        MyStudio mine = studioQueries.mine(viewer);
        StudioView studio = mine.studio();
        StudioApplication application = mine.pendingApplication();
        return new MyStudioStateResponse(
                studio == null ? null : response(studio),
                application == null ? null : MyStudioApplicationResponse.of(application));
    }

    @Override
    public ResponseEntity<ApplicationCreatedResponse> applyForStudio(
            @CurrentUserId String callerId, StudioApplicationRequest request) {
        String id = studioApplicationService
                .submit(member(callerId), request.name(), request.intro())
                .value();
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApplicationCreatedResponse(id));
    }

    @Override
    public MyStudioResponse renameMyStudio(@CurrentUserId String callerId, StudioNameRequest request) {
        return response(studioAllocationService.rename(member(callerId), request.name()));
    }

    @Override
    public ResponseEntity<Void> lockMyStudio(@CurrentUserId String callerId, StudioLockRequest request) {
        // @Valid has refused a null password already.
        studioAllocationService.lock(member(callerId), Objects.requireNonNull(request.password()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> unlockMyStudio(@CurrentUserId String callerId) {
        studioAllocationService.unlock(member(callerId));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> returnMyStudio(@CurrentUserId String callerId) {
        studioAllocationService.returnStudio(member(callerId));
        return ResponseEntity.noContent().build();
    }

    private MyStudioResponse response(StudioView studio) {
        return MyStudioResponse.of(studio);
    }
}
