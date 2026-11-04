package com.jeeklee.loft.upload.application.service;

import java.util.List;

/** A person's uploads, newest first, with what they use of their quota. */
public record MyUploads(List<UploadView> items, long usedBytes, long limitBytes) {

    public MyUploads {
        items = List.copyOf(items);
    }
}
