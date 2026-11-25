package com.jeeklee.loft.track.application.dto;

import java.io.InputStream;
import lombok.NonNull;

/** A cover image as sent; its format is read from its bytes, never from a name or a client content type. */
public record CoverInput(@NonNull InputStream data) {}
