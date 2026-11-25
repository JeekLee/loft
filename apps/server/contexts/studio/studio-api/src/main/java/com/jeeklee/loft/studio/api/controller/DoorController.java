package com.jeeklee.loft.studio.api.controller;

import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.shared.support.security.annotation.CurrentUserId;
import com.jeeklee.loft.shared.support.security.annotation.RequireAuthority;
import com.jeeklee.loft.shared.support.security.enums.Authority;
import com.jeeklee.loft.studio.api.api.DoorApi;
import com.jeeklee.loft.studio.api.response.MyStudioResponse;
import com.jeeklee.loft.studio.application.dto.StudioView;
import com.jeeklee.loft.studio.application.service.StudioDoorService;
import com.jeeklee.loft.studio.domain.exception.StudioErrorCode;
import com.jeeklee.loft.studio.domain.model.studio.DoorPhoto;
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
        return new PhotoVersion(studioDoorService.put(StudioIds.member(callerId), Arrays.copyOf(buffer, count)));
    }

    private static RuntimeException tooLarge() {
        return ExceptionCreator.create(StudioErrorCode.DOOR_PHOTO_TOO_LARGE);
    }

    public ResponseEntity<Void> deleteDoorPhoto(@CurrentUserId String callerId) {
        studioDoorService.remove(StudioIds.member(callerId));
        return ResponseEntity.noContent().build();
    }

    public MyStudioResponse putDoorPlate(@CurrentUserId String callerId, PlateRequest request) {
        return response(studioDoorService.plate(StudioIds.member(callerId), request.color()));
    }

    public MyStudioResponse putDoorIntro(@CurrentUserId String callerId, IntroRequest request) {
        return response(studioDoorService.intro(StudioIds.member(callerId), request.intro()));
    }

    public ResponseEntity<byte[]> getDoorPhoto(String id, long version) {
        return ResponseEntity.ok()
                .contentType(MediaType.IMAGE_PNG)
                .header("Cache-Control", "private, max-age=31536000, immutable")
                .body(studioDoorService.read(StudioIds.studio(id), version));
    }

    @RequireAuthority(Authority.ADMIN)
    public ResponseEntity<Void> adminDeleteDoorPhoto(String id) {
        studioDoorService.removeAsAdmin(StudioIds.studio(id));
        return ResponseEntity.noContent().build();
    }

    private MyStudioResponse response(StudioView studio) {
        return MyStudioResponse.of(studio);
    }
}
