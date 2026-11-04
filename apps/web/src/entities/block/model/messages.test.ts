import { describe, expect, it } from "vitest";

import { ApiError } from "@/shared/api/http";

import { moderationErrorKey } from "./messages";

describe("moderationErrorKey", () => {
  it.each([
    [new ApiError(429, "COM-429"), "moderation.error.tooMany"],
    [new ApiError(404, "MOD-002"), "moderation.error.gone"],
    [new ApiError(409, "MOD-003"), "moderation.error.blockLimit"],
    [new ApiError(500, "COM-500"), "moderation.error.generic"],
    [new TypeError("offline"), "moderation.error.generic"],
  ])("%s → %s", (error, key) => {
    expect(moderationErrorKey(error)).toBe(key);
  });
});
