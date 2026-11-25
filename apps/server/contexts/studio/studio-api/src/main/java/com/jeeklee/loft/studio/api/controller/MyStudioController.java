package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.studio.api.api.MyStudioApi;
import com.jeeklee.loft.studio.api.request.StudioApplicationRequest;
import com.jeeklee.loft.studio.api.request.StudioLockRequest;
import com.jeeklee.loft.studio.api.request.StudioNameRequest;
import com.jeeklee.loft.studio.api.response.ApplicationCreatedResponse;
import com.jeeklee.loft.studio.api.response.MyStudioApplicationResponse;
import com.jeeklee.loft.studio.api.response.MyStudioResponse;
import com.jeeklee.loft.studio.api.response.MyStudioStateResponse;
import com.jeeklee.loft.studio.application.dto.MyStudioData;
import com.jeeklee.loft.studio.application.dto.StudioApplicationData;
import com.jeeklee.loft.studio.application.dto.StudioData;
import com.jeeklee.loft.studio.application.service.StudioAllocationPresentationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationPresentationService;
import com.jeeklee.loft.studio.application.service.StudioQueryPresentationService;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@link MyStudioApi}: the viewer (callerId name = identity {@code UserId}) acting on their own studio. */
@RestController
@RequiredArgsConstructor
public class MyStudioController implements MyStudioApi {

    private final StudioQueryPresentationService studioQueryPresentationService;
    private final StudioApplicationPresentationService studioApplicationPresentationService;
    private final StudioAllocationPresentationService studioAllocationPresentationService;

    @Override
    public MyStudioStateResponse getMyStudio(@CurrentUserId String callerId) {
        String viewer = callerId;
        MyStudioData mine = studioQueryPresentationService.myStudio(viewer);
        StudioData studio = mine.studio();
        StudioApplicationData application = mine.pendingApplication();
        return new MyStudioStateResponse(
                studio == null ? null : response(studio),
                application == null ? null : MyStudioApplicationResponse.of(application));
    }

    @Override
    public ResponseEntity<ApplicationCreatedResponse> applyForStudio(
            @CurrentUserId String callerId, StudioApplicationRequest request) {
        String id = studioApplicationPresentationService.submitApplication(callerId, request.name(), request.intro());
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApplicationCreatedResponse(id));
    }

    @Override
    public MyStudioResponse renameMyStudio(@CurrentUserId String callerId, StudioNameRequest request) {
        return response(studioAllocationPresentationService.renameStudio(callerId, request.name()));
    }

    @Override
    public ResponseEntity<Void> lockMyStudio(@CurrentUserId String callerId, StudioLockRequest request) {
        // @Valid has refused a null password already.
        studioAllocationPresentationService.lockStudio(callerId, Objects.requireNonNull(request.password()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> unlockMyStudio(@CurrentUserId String callerId) {
        studioAllocationPresentationService.unlockStudio(callerId);
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> returnMyStudio(@CurrentUserId String callerId) {
        studioAllocationPresentationService.returnOwnedStudio(callerId);
        return ResponseEntity.noContent().build();
    }

    private MyStudioResponse response(StudioData studio) {
        return MyStudioResponse.of(studio);
    }
}
