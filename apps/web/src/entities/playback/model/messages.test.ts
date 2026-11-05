import { describe, expect, it } from "vitest";

import { ApiError } from "@/shared/api/http";
import { t } from "@/shared/lib/i18n";

import { playbackErrorKey } from "./messages";

describe("playbackErrorKey", () => {
  it.each([
    [new ApiError(400, "PLY-001"), "playback.error.notYouTube"],
    [new ApiError(400, "PLY-002"), "playback.error.unplayableVideo"],
    [new ApiError(400, "PLY-003"), "playback.error.badDuration"],
    [new ApiError(409, "PLY-004"), "playback.error.queueFull"],
    [new ApiError(403, "PLY-005"), "playback.error.notInside"],
    [new ApiError(403, "PLY-006"), "playback.error.forbidden"],
    [new ApiError(404, "PLY-007"), "playback.error.gone"],
    [new ApiError(400, "PLY-009"), "playback.error.badDelay"],
    [new ApiError(503, "PLY-011"), "playback.error.youtubeDown"],
    [new ApiError(400, "PLY-012"), "playback.error.notUpload"],
    [new ApiError(400, "PLY-014"), "playback.soundcloud.invalid"],
    [new ApiError(503, "PLY-015"), "playback.soundcloud.unavailable"],
    [new ApiError(404, "PLY-013"), "playback.error.uploadGone"],
    [new ApiError(429, "COM-429"), "playback.error.tooMany"],
    [new ApiError(500, null), "playback.error.generic"],
    [new Error("network"), "playback.error.generic"],
  ])("%s → %s", (error, key) => {
    expect(playbackErrorKey(error)).toBe(key);
  });

  it("has the plan's copy", () => {
    expect(t("playback.error.unplayableVideo")).toBe("이 영상은 재생할 수 없어요");
    expect(t("playback.error.tooMany")).toBe("잠시 후 다시 시도해 주세요");
    expect(t("playback.error.uploadGone")).toBe("업로드를 찾을 수 없어요");
  });
});
