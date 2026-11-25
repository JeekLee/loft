package com.jeeklee.loft.track.application.dto;

import java.util.List;
import lombok.NonNull;

public record MyUploadsDto(@NonNull List<UploadDto> items, long usedBytes, long limitBytes) {}
