/** R7: 1–500 code points, counted like the server. */
export const MAX_MESSAGE_LENGTH = 500;
export const messageLength = (text: string): number => [...text].length;

type KeyLike = { key: string; shiftKey: boolean; isComposing: boolean; keyCode: number; altKey: boolean; ctrlKey: boolean; metaKey: boolean };
/**
 * Enter sends, Shift+Enter is a newline (R23). The Enter that ends an IME composition (Korean) never sends:
 * `isComposing` covers most browsers and keyCode 229 the rest.
 */
export const isSendKey = (event: KeyLike): boolean =>
  event.key === "Enter" && !event.shiftKey && !event.isComposing && event.keyCode !== 229 && !event.altKey && !event.ctrlKey && !event.metaKey;

/**
 * One `clientId` per send attempt (R10/R24): a retry of the same text to the same person reuses it, so a send that
 * reached the server before its answer was lost is not stored twice. A success or an edit starts a new attempt.
 */
export function createSendAttempts(newId: () => string = () => crypto.randomUUID()) {
  let pending: { recipientId: string; body: string; clientId: string } | null = null;
  return {
    clientIdFor(recipientId: string, body: string): string {
      if (pending?.recipientId !== recipientId || pending.body !== body) pending = { recipientId, body, clientId: newId() };
      return pending.clientId;
    },
    succeeded(clientId: string) {
      if (pending?.clientId === clientId) pending = null;
    },
  };
}

/**
 * FWW m3: the field after a send succeeded. The field stays editable while a send is pending, so clear only the text
 * that was sent: what was typed after it stays (a leading line break dropped); an edit inside the sent text keeps all.
 */
export function afterSent(current: string, sent: string): string {
  if (current === sent) return "";
  return current.startsWith(sent) ? current.slice(sent.length).replace(/^\n/, "") : current;
}

/** "닉네임#태그" (four-digit tag), the only way to find someone (R10: exact match, no list). */
export function parseHandle(input: string): { name: string; tag: string } | null {
  const match = /^(.+)#(\d{4})$/u.exec(input.trim());
  const name = match?.[1]?.trim();
  return match && name ? { name, tag: match[2]! } : null;
}
