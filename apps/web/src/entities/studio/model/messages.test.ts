import { describe, expect, it } from "vitest";
import { ApiError } from "@/shared/api/http";
import { t } from "@/shared/lib/i18n";
import { isStaleStudioError, studioErrorMessage } from "./messages";

describe("STU-040 (approving a deleted applicant)", () => {
  const error = new ApiError(409, "STU-040");

  it("says the applicant left instead of the generic failure", () => {
    expect(studioErrorMessage(error)).toBe(t("studio.error.applicantDeleted"));
    expect(studioErrorMessage(error)).not.toBe(t("studio.error.failed"));
  });

  it("refreshes the admin lists", () => {
    expect(isStaleStudioError(error)).toBe(true);
  });
});
