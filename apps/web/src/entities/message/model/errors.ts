import { isApiError } from "@/shared/api/http";

const CODES = ["MSG-001", "MSG-002", "MSG-003", "MSG-004", "MSG-005", "MSG-006", "MSG-007", "MSG-008", "MSG-009", "MSG-010"] as const;
type MessageCode = (typeof CODES)[number];
export type MessageErrorKey = `message.error.${MessageCode}` | "message.error.failed";
const isCode = (code: string | null | undefined): code is MessageCode => (CODES as readonly (string | null | undefined)[]).includes(code);
/** i18n key for a refusal code (`canSend/refusal` or a refused request); anything else is the generic failure. */
export const messageRefusalKey = (code: string | null | undefined): MessageErrorKey => isCode(code) ? `message.error.${code}` : "message.error.failed";
export const messageErrorKey = (error: unknown): MessageErrorKey => messageRefusalKey(isApiError(error) ? error.code : null);
/** The refusal code a failed request carries, if it is one of the message codes. */
export const messageErrorCode = (error: unknown): MessageCode | null => isApiError(error) && isCode(error.code) ? error.code : null;
