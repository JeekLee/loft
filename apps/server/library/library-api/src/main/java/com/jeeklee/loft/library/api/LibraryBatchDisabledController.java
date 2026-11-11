package com.jeeklee.loft.library.api;

import com.jeeklee.loft.shared.exception.CommonErrorCode;
import com.jeeklee.loft.shared.exception.ExceptionCreator;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/** Avoid a 405 from the existing DELETE /items/{id} mapping when batch is disabled. */
@Hidden
@RestController
@LibraryFeature
@ConditionalOnProperty(prefix = "loft.features", name = "studio-playlist", havingValue = "false", matchIfMissing = true)
public class LibraryBatchDisabledController {
    @PostMapping("/api/library/items/enqueue-batch")
    public void enqueueBatch() {
        throw ExceptionCreator.create(CommonErrorCode.NOT_FOUND);
    }
}
