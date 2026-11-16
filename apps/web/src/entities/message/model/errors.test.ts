import { describe, expect, it } from "vitest";
import { ApiError } from "@/shared/api/http";
import { t } from "@/shared/lib/i18n";
import { messageErrorCode, messageErrorKey, messageRefusalKey, standingRefusal } from "./errors";

/** Copy per code, exactly as docs/NAMING.md (S1) lists it. */
const NAMING = {
  "MSG-001": "쪽지는 1–500자로 써 주세요",
  "MSG-002": "찾을 수 없는 사람이에요",
  "MSG-003": "나에게는 쪽지를 보낼 수 없어요",
  "MSG-004": "쪽지를 받지 않는 사람이에요",
  "MSG-005": "친구에게서만 쪽지를 받는 사람이에요",
  "MSG-006": "차단한 사람에게는 쪽지를 보낼 수 없어요",
  "MSG-007": "오늘은 친구가 아닌 사람에게 더 보낼 수 없어요. 내일 다시 보내 주세요",
  "MSG-008": "너무 빨리 보내고 있어요. 잠시 뒤에 보내 주세요",
  "MSG-009": "대화를 찾을 수 없어요",
  "MSG-010": "쪽지 요청이 올바르지 않아요",
} as const;

describe("refusal copy per MSG code (R25)", () => {
  it.each(Object.entries(NAMING))("%s from canSend/refusal and from a refused send", (code, copy) => {
    expect(t(messageRefusalKey(code))).toBe(copy);
    const status = code === "MSG-007" || code === "MSG-008" ? 429 : code === "MSG-002" || code === "MSG-009" ? 404 : 403;
    expect(t(messageErrorKey(new ApiError(status, code)))).toBe(copy);
    expect(messageErrorCode(new ApiError(status, code))).toBe(code);
  });
  it("anything else is the generic failure, never a raw code", () => {
    expect(t(messageErrorKey(new ApiError(500, "COM-500")))).toBe("쪽지를 보내지 못했어요. 다시 시도해 주세요");
    expect(t(messageErrorKey(new TypeError("network")))).toBe("쪽지를 보내지 못했어요. 다시 시도해 주세요");
    expect(messageErrorCode(new ApiError(500, "COM-500"))).toBeNull();
  });
});

describe("standingRefusal (one rule for the composer and 새 쪽지)", () => {
  it.each([[null, null], [{ canSend: true, refusal: null }, null], [{ canSend: false, refusal: "MSG-005" }, "MSG-005"], [{ canSend: false, refusal: null }, "MSG-004"]] as const)("%j → %s", (reach, code) => {
    expect(standingRefusal(reach)).toBe(code);
  });
});
