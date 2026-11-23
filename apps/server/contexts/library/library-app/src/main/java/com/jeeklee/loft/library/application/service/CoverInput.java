package com.jeeklee.loft.library.application.service;

import java.io.InputStream;
import java.util.Objects;

/** A cover image as sent; its format is read from its bytes, never from a name or a client content type. */
public record CoverInput(InputStream data) {

    public CoverInput {
        Objects.requireNonNull(data, "data");
    }
}
