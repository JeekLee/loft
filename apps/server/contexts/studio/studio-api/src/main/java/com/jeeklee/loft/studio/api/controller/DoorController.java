package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.studio.api.api.DoorApi;
import com.jeeklee.loft.studio.api.response.MyStudioResponse;
import com.jeeklee.loft.studio.application.dto.StudioData;
import com.jeeklee.loft.studio.application.service.StudioDoorService;
import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class DoorController implements DoorApi {
    private final StudioDoorService studioDoorService;

    public PhotoVersion putDoorPhoto(@CurrentUserId String callerId, HttpServletRequest request) throws IOException {
        if (request.getContentLengthLong() > StudioDoorService.MAX_PHOTO_BYTES) throw tooLarge();
        byte[] buffer = new byte[StudioDoorService.MAX_PHOTO_BYTES + 1];
        var input = request.getInputStream();
        int count = 0;
        while (count < buffer.length) {
            int read = input.read(buffer, count, buffer.length - count);
            if (read < 0) break;
            count += read;
        }
        if (count > StudioDoorService.MAX_PHOTO_BYTES) throw tooLarge();
        return new PhotoVersion(studioDoorService.putPhoto(callerId, Arrays.copyOf(buffer, count)));
    }

    private static RuntimeException tooLarge() {
        return StudioDoorService.photoTooLarge();
    }

    public ResponseEntity<Void> deleteDoorPhoto(@CurrentUserId String callerId) {
        studioDoorService.removePhoto(callerId);
        return ResponseEntity.noContent().build();
    }

    public MyStudioResponse putDoorPlate(@CurrentUserId String callerId, PlateRequest request) {
        return response(studioDoorService.changePlate(callerId, request.color()));
    }

    public MyStudioResponse putDoorIntro(@CurrentUserId String callerId, IntroRequest request) {
        return response(studioDoorService.changeIntro(callerId, request.intro()));
    }

    public ResponseEntity<byte[]> getDoorPhoto(String id, long version) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .header("Cache-Control", "private, max-age=31536000, immutable")
                .body(studioDoorService.readPhoto(id, version));
    }

    @RequireAuthority(Authority.ADMIN)
    public ResponseEntity<Void> adminDeleteDoorPhoto(String id) {
        studioDoorService.removePhotoAsAdmin(id);
        return ResponseEntity.noContent().build();
    }

    private MyStudioResponse response(StudioData studio) {
        return MyStudioResponse.of(studio);
    }
}
