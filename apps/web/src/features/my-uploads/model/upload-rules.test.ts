import { describe, expect, it } from "vitest";

import { ApiError } from "@/shared/api/http";

import {
  checkCoverFile,
  checkLyrics,
  checkMp3File,
  checkTitle,
  detectLyricsKind,
  formatMegabytes,
  MAX_MP3_BYTES,
  uploadErrorKey,
} from "./upload-rules";

const file = (name: string, size: number, type: string) => {
  const f = new File([], name, { type });
  Object.defineProperty(f, "size", { value: size });
  return f;
};

describe("checkMp3File", () => {
  it("takes an mp3 up to exactly 20 MiB", () => {
    expect(MAX_MP3_BYTES).toBe(20 * 1024 * 1024);
    expect(checkMp3File(file("a.mp3", MAX_MP3_BYTES, "audio/mpeg"))).toBeNull();
  });

  it("refuses one byte more, before sending (UPL-002's text)", () => {
    expect(checkMp3File(file("a.mp3", MAX_MP3_BYTES + 1, "audio/mpeg"))).toBe("upload.error.tooLarge");
  });

  it("refuses what is neither .mp3 nor audio/mpeg", () => {
    expect(checkMp3File(file("a.wav", 10, "audio/wav"))).toBe("upload.error.notMp3");
    expect(checkMp3File(file("a.png", 10, "image/png"))).toBe("upload.error.notMp3");
    expect(checkMp3File(file("A.MP3", 10, ""))).toBeNull();
    expect(checkMp3File(file("noext", 10, "audio/mpeg"))).toBeNull();
  });

  it("refuses an empty file", () => {
    expect(checkMp3File(file("a.mp3", 0, "audio/mpeg"))).toBe("upload.error.notMp3");
  });
});

describe("checkCoverFile", () => {
  it("takes jpg, png and webp up to 2 MiB", () => {
    for (const type of ["image/jpeg", "image/png", "image/webp"]) expect(checkCoverFile(file("c", 2 * 1024 * 1024, type))).toBeNull();
  });
  it("refuses other types and bigger files", () => {
    expect(checkCoverFile(file("c.gif", 10, "image/gif"))).toBe("upload.error.cover");
    expect(checkCoverFile(file("c.png", 2 * 1024 * 1024 + 1, "image/png"))).toBe("upload.error.cover");
  });
});

describe("checkTitle", () => {
  it("allows empty (the server picks ID3 or the file name) and 1–100 code points", () => {
    expect(checkTitle("")).toBeNull();
    expect(checkTitle("   ")).toBeNull();
    expect(checkTitle("가")).toBeNull();
    expect(checkTitle("😀".repeat(100))).toBeNull();
    expect(checkTitle("가".repeat(101))).toBe("upload.error.title");
  });
});

describe("checkLyrics", () => {
  it("allows up to 10,000 code points", () => {
    expect(checkLyrics("가".repeat(10_000), "TEXT")).toBeNull();
    expect(checkLyrics("가".repeat(10_001), "TEXT")).toBe("upload.error.lyrics");
  });
  it("refuses LRC without a single time tag", () => {
    expect(checkLyrics("그냥 가사", "LRC")).toBe("upload.error.lrcWithoutTimes");
    expect(checkLyrics("[00:01.00]하나", "LRC")).toBeNull();
  });
});

describe("detectLyricsKind", () => {
  it("is NONE for nothing, LRC with a [mm:ss(.xx)] line, TEXT otherwise", () => {
    expect(detectLyricsKind("")).toBe("NONE");
    expect(detectLyricsKind("  \n ")).toBe("NONE");
    expect(detectLyricsKind("[ti:제목]\n[00:12.34]첫 줄\n[00:15]둘째 줄")).toBe("LRC");
    expect(detectLyricsKind("[01:02]하나")).toBe("LRC");
    expect(detectLyricsKind("[1:5]한 자리 초")).toBe("LRC");
    expect(detectLyricsKind("[ti:제목]\n그냥 가사")).toBe("TEXT");
    expect(detectLyricsKind("첫 줄\n[후렴]\n둘째 줄")).toBe("TEXT");
  });
});

describe("formatMegabytes", () => {
  it("shows whole MB, one decimal under 10 MB", () => {
    expect(formatMegabytes(57 * 1024 * 1024)).toBe("57MB");
    expect(formatMegabytes(200 * 1024 * 1024)).toBe("200MB");
    expect(formatMegabytes(4.25 * 1024 * 1024)).toBe("4.3MB");
    expect(formatMegabytes(0)).toBe("0MB");
  });
});

describe("uploadErrorKey", () => {
  it("maps the plan's UPL codes and 429", () => {
    expect(uploadErrorKey(new ApiError(400, "UPL-001"))).toBe("upload.error.notMp3");
    expect(uploadErrorKey(new ApiError(413, "UPL-002"))).toBe("upload.error.tooLarge");
    expect(uploadErrorKey(new ApiError(413, null))).toBe("upload.error.tooLarge");
    expect(uploadErrorKey(new ApiError(409, "UPL-003"))).toBe("upload.error.quota");
    expect(uploadErrorKey(new ApiError(404, "UPL-004"))).toBe("upload.error.gone");
    expect(uploadErrorKey(new ApiError(400, "UPL-005"))).toBe("upload.error.lyricsInvalid");
    expect(uploadErrorKey(new ApiError(400, "UPL-006"))).toBe("upload.error.title");
    expect(uploadErrorKey(new ApiError(400, "UPL-007"))).toBe("upload.error.cover");
    expect(uploadErrorKey(new ApiError(503, "UPL-008"))).toBe("upload.error.storage");
    expect(uploadErrorKey(new ApiError(429, "COM-429"))).toBe("upload.error.tooMany");
    expect(uploadErrorKey(new ApiError(0, null))).toBe("upload.error.generic");
    expect(uploadErrorKey(new Error("x"))).toBe("upload.error.generic");
  });
});
