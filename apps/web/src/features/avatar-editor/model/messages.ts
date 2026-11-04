import { isApiError } from "@/shared/api/http";
import { t } from "@/shared/lib/i18n";

/** Message for a failed `PUT /api/me/avatar` (W4: IDN-006 = an id is not an option of its axis). */
export function avatarErrorMessage(error: unknown): string {
  return isApiError(error) && error.code === "IDN-006" ? t("avatar.error.unknownOption") : t("avatar.error.failed");
}

/** Text of a manifest i18n key (`avatar.*` in ko.json); the keys come from the art manifest, not from code. */
export function manifestText(key: string): string {
  return t(key as never) as string;
}
