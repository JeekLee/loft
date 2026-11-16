import { isApiError } from "@/shared/api/http";
import { t } from "@/shared/lib/i18n";
import {
  STUDIO_INTRO_MAX_LENGTH,
  STUDIO_NAME_MAX_LENGTH,
  STUDIO_PASSWORD_MAX_LENGTH,
  STUDIO_PASSWORD_MIN_LENGTH,
  STUDIO_REASON_MAX_LENGTH,
  type StudioTextIssue,
} from "@/shared/lib/studio";

/** Live messages for a rule a field breaks (client mirror of STU-009/010/011/014). */
export const studioIssueMessages = {
  name: (issue: StudioTextIssue): string => {
    if (issue === "newline") return t("studio.issue.name.newline");
    if (issue === "tooLong") return t("studio.issue.name.tooLong", { max: STUDIO_NAME_MAX_LENGTH });
    return t("studio.issue.name.empty");
  },
  intro: (): string => t("studio.issue.intro.tooLong", { max: STUDIO_INTRO_MAX_LENGTH }),
  password: (issue: StudioTextIssue): string =>
    issue === "tooLong"
      ? t("studio.issue.password.tooLong", { max: STUDIO_PASSWORD_MAX_LENGTH })
      : t("studio.issue.password.tooShort", { min: STUDIO_PASSWORD_MIN_LENGTH }),
  reason: (issue: StudioTextIssue): string =>
    issue === "tooLong"
      ? t("studio.issue.reason.tooLong", { max: STUDIO_REASON_MAX_LENGTH })
      : t("studio.issue.reason.empty"),
};

/** Message for a failed studio request (M4 plan error table, STU-008..014; STU-040; COM-403 for non-admins). */
export function studioErrorMessage(error: unknown): string {
  switch (isApiError(error) ? error.code : null) {
    case "STU-008":
      return t("studio.error.alreadyHas");
    case "STU-009":
      return t("studio.error.name");
    case "STU-010":
      return t("studio.error.intro");
    case "STU-011":
      return t("studio.error.password");
    case "STU-012":
      return t("studio.error.notOwner");
    case "STU-013":
      return t("studio.error.stale");
    case "STU-014":
      return t("studio.error.reason");
    case "STU-040":
      return t("studio.error.applicantDeleted");
    case "COM-403":
      return t("studio.error.forbidden");
    default:
      return t("studio.error.failed");
  }
}

const staleStudioCodes: ReadonlySet<string> = new Set(["STU-008", "STU-012", "STU-013", "STU-040"]);

/** The server's state no longer matches what the screen showed: refetch after this error. */
export function isStaleStudioError(error: unknown): boolean {
  return isApiError(error) && error.code !== null && staleStudioCodes.has(error.code);
}

/** "3층 2호". */
export function studioLocation(floor: number, slot: number): string {
  return t("studio.location", { floor, slot });
}
