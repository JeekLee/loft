package com.jeeklee.loft.studio.api;

import static com.jeeklee.loft.studio.api.StudioIds.member;

import com.jeeklee.loft.studio.api.request.StudioApplicationRequest;
import com.jeeklee.loft.studio.api.request.StudioLockRequest;
import com.jeeklee.loft.studio.api.request.StudioNameRequest;
import com.jeeklee.loft.studio.api.response.ApplicationCreatedResponse;
import com.jeeklee.loft.studio.api.response.MyStudioApplicationResponse;
import com.jeeklee.loft.studio.api.response.MyStudioResponse;
import com.jeeklee.loft.studio.api.response.MyStudioStateResponse;
import com.jeeklee.loft.studio.api.response.StudioNoticeResponse;
import com.jeeklee.loft.studio.application.service.MyStudio;
import com.jeeklee.loft.studio.application.service.StudioAllocationService;
import com.jeeklee.loft.studio.application.service.StudioApplicationService;
import com.jeeklee.loft.studio.application.service.StudioDesigns;
import com.jeeklee.loft.studio.application.service.StudioNoticeService;
import com.jeeklee.loft.studio.application.service.StudioQueries;
import com.jeeklee.loft.studio.application.service.StudioView;
import com.jeeklee.loft.studio.domain.model.MemberId;
import com.jeeklee.loft.studio.domain.model.StudioApplication;
import java.security.Principal;
import java.util.Objects;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

/** {@link MyStudioApi}: the viewer (principal name = identity {@code UserId}) acting on their own studio. */
@RestController
@StudioFeature
public class MyStudioController implements MyStudioApi {

    private final StudioDesigns designs;
    private final StudioQueries queries;
    private final StudioNoticeService notices;
    private final StudioApplicationService applications;
    private final StudioAllocationService allocation;

    public MyStudioController(
            StudioQueries queries,
            StudioNoticeService notices,
            StudioApplicationService applications,
            StudioAllocationService allocation,
            StudioDesigns designs) {
        this.designs = designs;
        this.queries = queries;
        this.notices = notices;
        this.applications = applications;
        this.allocation = allocation;
    }

    @Override
    public MyStudioStateResponse getMyStudio(Principal principal) {
        MemberId viewer = member(principal);
        MyStudio mine = queries.mine(viewer);
        StudioView studio = mine.studio();
        StudioApplication application = mine.pendingApplication();
        return new MyStudioStateResponse(
                studio == null ? null : response(studio),
                application == null ? null : MyStudioApplicationResponse.of(application),
                notices.notices(viewer).stream().map(StudioNoticeResponse::of).toList());
    }

    @Override
    public ResponseEntity<ApplicationCreatedResponse> applyForStudio(
            Principal principal, StudioApplicationRequest request) {
        String id = applications
                .submit(member(principal), request.name(), request.intro())
                .value();
        return ResponseEntity.status(HttpStatus.CREATED).body(new ApplicationCreatedResponse(id));
    }

    @Override
    public ResponseEntity<Void> ackStudioNotice(Principal principal, String id) {
        notices.ackNotice(member(principal), StudioIds.notice(id));
        return ResponseEntity.noContent().build();
    }

    @Override
    public MyStudioResponse renameMyStudio(Principal principal, StudioNameRequest request) {
        return response(allocation.rename(member(principal), request.name()));
    }

    @Override
    public ResponseEntity<Void> lockMyStudio(Principal principal, StudioLockRequest request) {
        // @Valid has refused a null password already.
        allocation.lock(member(principal), Objects.requireNonNull(request.password()));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> unlockMyStudio(Principal principal) {
        allocation.unlock(member(principal));
        return ResponseEntity.noContent().build();
    }

    @Override
    public ResponseEntity<Void> returnMyStudio(Principal principal) {
        allocation.returnStudio(member(principal));
        return ResponseEntity.noContent().build();
    }

    private MyStudioResponse response(StudioView studio) {
        return MyStudioResponse.of(studio.withDesign(designs.visible(studio.design())));
    }
}
