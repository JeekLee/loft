import { isApiError } from "@/shared/api/http";
const errors = {
  "SOC-001": "friends.error.format", "SOC-002": "friends.error.notFound", "SOC-003": "friends.error.closed",
  "SOC-004": "friends.error.self", "SOC-005": "friends.error.already", "SOC-006": "friends.error.friendLimit",
  "SOC-007": "friends.error.requestLimit", "SOC-008": "friends.error.rate", "SOC-009": "friends.error.missing", "SOC-010": "friends.error.noStudio",
} as const;
export function friendErrorKey(error: unknown) {
  return isApiError(error) && error.code !== null && error.code in errors ? errors[error.code as keyof typeof errors] : "friends.error.network";
}
