package com.jeeklee.loft.studio.api;

import com.jeeklee.loft.studio.api.response.MyStudioResponse;
import com.jeeklee.loft.studio.application.service.StudioDoorService;
import java.security.Principal;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@StudioFeature
public class DoorController implements DoorApi {
    private final StudioDoorService doors;

    public DoorController(StudioDoorService doors) {
        this.doors = doors;
    }

    public PhotoVersion putDoorPhoto(Principal principal, byte[] png) {
        return new PhotoVersion(doors.put(StudioIds.member(principal), png));
    }

    public ResponseEntity<Void> deleteDoorPhoto(Principal principal) {
        doors.remove(StudioIds.member(principal));
        return ResponseEntity.noContent().build();
    }

    public MyStudioResponse putDoorPlate(Principal principal, PlateRequest request) {
        return MyStudioResponse.of(doors.plate(StudioIds.member(principal), request.color()));
    }

    public MyStudioResponse putDoorIntro(Principal principal, IntroRequest request) {
        return MyStudioResponse.of(doors.intro(StudioIds.member(principal), request.intro()));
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
}
