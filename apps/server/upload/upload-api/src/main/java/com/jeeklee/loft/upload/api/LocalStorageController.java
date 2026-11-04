package com.jeeklee.loft.upload.api;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import com.jeeklee.loft.upload.application.port.LocalObject;
import com.jeeklee.loft.upload.application.port.SignedLocalObjects;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import java.time.Duration;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the local object store's signed read URLs ({@code loft.storage.kind=local}, the default): {@code GET
 * /api/storage/local/<key>?exp=&sig=}. Authorised by the signature alone (the security chain lets anyone through; an
 * {@code <audio>} element fetches it); a wrong signature or an expired URL is 403 {@code COM-403}, a deleted object
 * 404. {@code Range} requests get 206 (Spring serves byte ranges of a {@link Resource}). Not part of the REST contract
 * (the URLs come from the API, clients never build them).
 */
@Hidden
@RestController
@ConditionalOnExpression("${" + UploadFeature.PROPERTY + ":false} and '${loft.storage.kind:local}' == 'local'")
public class LocalStorageController {

    static final String PREFIX = "/api/storage/local/";

    private final SignedLocalObjects objects;

    public LocalStorageController(SignedLocalObjects objects) {
        this.objects = objects;
    }

    @GetMapping(PREFIX + "**")
    public ResponseEntity<Resource> read(
            HttpServletRequest request, @RequestParam("exp") long expires, @RequestParam("sig") String signature) {
        String path = request.getRequestURI().substring(request.getContextPath().length());
        String key = path.substring(PREFIX.length());
        Optional<LocalObject> object = objects.open(key, expires, signature);
        if (object.isEmpty()) {
            throw ExceptionCreator.create(CommonErrorCode.NOT_FOUND);
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(object.get().contentType()))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePrivate())
                .body(new FileSystemResource(object.get().file()));
    }
}
