import type { StudioUserRef } from "@/shared/api/studio";

/**
 * `이름#1234`, or `deletedLabel` ("탈퇴한 사용자", `admin.deletedUser`) when the account was deleted: the server
 * then sends name and tag as null (ruling R23).
 */
export function userDisplay(user: StudioUserRef, deletedLabel: string): string {
  return user.name === null || user.tag === null ? deletedLabel : `${user.name}#${user.tag}`;
}
