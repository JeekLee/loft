package com.jeeklee.loft.shared.storage;

import java.nio.file.Path;

/** A stored object on the local disk and the media type it is served with. */
public record LocalObject(Path file, String contentType) {}
