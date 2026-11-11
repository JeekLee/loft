package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.studio.api.response.MyStudioResponse;
import com.jeeklee.loft.studio.application.service.StudioDesigns;
import com.jeeklee.loft.studio.application.service.StudioDoorService;
import com.jeeklee.loft.studio.application.service.StudioView;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.DoorPhoto;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.security.Principal;
import java.util.Arrays;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@StudioFeature
public class DoorController implements DoorApi {
    private final StudioDesigns designs;
    private final StudioDoorService doors;

    public DoorController(StudioDoorService doors, StudioDesigns designs) {
        this.designs = designs;
        this.doors = doors;
    }

    public PhotoVersion putDoorPhoto(Principal principal, HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > DoorPhoto.MAX_BYTES) throw tooLarge();
        byte[] buffer = new byte[DoorPhoto.MAX_BYTES + 1];
        var input = request.getInputStream();
        int count = 0;
        while (count < buffer.length) {
            int read = input.read(buffer, count, buffer.length - count);
            if (read < 0) break;
            count += read;
        }
        if (count > DoorPhoto.MAX_BYTES) throw tooLarge();
        return new PhotoVersion(doors.put(StudioIds.member(principal), Arrays.copyOf(buffer, count)));
    }

    private static RuntimeException tooLarge() {
        return ExceptionCreator.create(StudioErrorCode.DOOR_PHOTO_TOO_LARGE);
    }

    public ResponseEntity<Void> deleteDoorPhoto(Principal principal) {
        doors.remove(StudioIds.member(principal));
        return ResponseEntity.noContent().build();
    }

    public MyStudioResponse putDoorPlate(Principal principal, PlateRequest request) {
        return response(doors.plate(StudioIds.member(principal), request.color()));
    }

    public MyStudioResponse putDoorIntro(Principal principal, IntroRequest request) {
        return response(doors.intro(StudioIds.member(principal), request.intro()));
    }

    public ResponseEntity<byte[]> getDoorPhoto(String id, long version) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .header("Cache-Control", "private, max-age=31536000, immutable")
                .body(doors.read(StudioIds.studio(id), version));
    }

    public ResponseEntity<Void> adminDeleteDoorPhoto(String id) {
        doors.removeAsAdmin(StudioIds.studio(id));
        return ResponseEntity.noContent().build();
    }

    private MyStudioResponse response(StudioView studio) {
        return MyStudioResponse.of(studio.withDesign(designs.visible(studio.design())));
    }
}
