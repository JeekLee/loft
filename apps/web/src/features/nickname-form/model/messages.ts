import { isApiError } from "@/shared/api/http";
import { t } from "@/shared/lib/i18n";
import { NICKNAME_MAX_LENGTH, NICKNAME_MIN_LENGTH, type NicknameIssue } from "@/shared/lib/nickname";

const limits = { min: NICKNAME_MIN_LENGTH, max: NICKNAME_MAX_LENGTH };

/** Live message for a rule the name breaks (client mirror of the server rules). */
export function nicknameIssueMessage(issue: NicknameIssue): string {
  return t(`nickname.issue.${issue}`, limits);
}

/** Message for a failed `PUT /api/me/nickname` (plan "REST 계약": IDN-001/002/003). */
export function nicknameErrorMessage(error: unknown): string {
  const code = isApiError(error) ? error.code : null;
  switch (code) {
    case "IDN-001":
      return t("nickname.error.invalid", limits);
    case "IDN-002":
      return nicknameIssueMessage("reserved");
    case "IDN-003":
      return t("nickname.error.tagsExhausted");
    default:
      return t("nickname.error.failed");
  }
}
