/** Java String.strip / Character.isWhitespace, matching bulletin's value objects (not JS trim). */
const EDGE_SPACE =
  // eslint-disable-next-line no-control-regex -- Java Character.isWhitespace includes these ASCII controls.
  /^[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+|[\u0009-\u000d\u001c-\u0020\u1680\u2000-\u2006\u2008-\u200a\u2028\u2029\u205f\u3000]+$/gu;
export const NOTICE_TITLE_MAX = 60;
export const NOTICE_BODY_MAX = 2000;
export const normalizeNoticeTitle = (raw: string) => raw.replace(EDGE_SPACE, "");
export const normalizeNoticeBody = (raw: string) => normalizeNoticeTitle(raw.replace(/\r\n?/gu, "\n"));
export const noticeLength = (value: string) => Array.from(value).length;
export const validNoticeText = (value: string, max: number) => noticeLength(value) >= 1 && noticeLength(value) <= max;
