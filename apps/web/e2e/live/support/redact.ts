// Secret redaction for live e2e evidence (M21 L2). Everything `support/diagnostics.ts` writes passes through
// `redactSecrets` (the whole JSON text, so also the server/LiveKit log tails and page-side traces): the evidence files
// are attached to reports and may be shared, while the run's LiveKit key/secret and the access tokens it signs are not
// to be written anywhere (e2e-live.sh). Patterns work on raw log lines and on JSON-escaped text alike.

const JWT = /eyJ[\w-]+\.[\w-]+\.[\w-]+/gu;
const TOKEN_PARAM = /([?&;](?:access_token|token)=)[^&\s"'\\]+/giu;
const AUTHORIZATION = /(authorization\\?["']?\s*[:=]\s*\\?["']?\s*(?:Bearer|Basic|Token)\s+)[^\s"'\\,]+/giu;
const API_KEY_FIELD = /(\\?"api_?[Kk]ey\\?": ?\\?")[^"\\]*/gu;

/** `text` with JWTs, token query parameters, Authorization credentials, `apiKey` fields and `secrets` replaced. */
export function redactSecrets(text: string, secrets: readonly (string | undefined)[] = runSecrets()): string {
  const literal = secrets.filter((s): s is string => !!s && s.length >= 8)
    .reduce((out, secret) => out.split(secret).join("<redacted>"), text);
  return literal
    .replace(JWT, "<jwt>")
    .replace(TOKEN_PARAM, "$1<redacted>")
    .replace(AUTHORIZATION, "$1<redacted>")
    .replace(API_KEY_FIELD, "$1<redacted>");
}

/** The run's LiveKit API key and secret (exported by e2e-live.sh under these names only). */
export const runSecrets = () => [process.env.LOFT_VOICE_LIVEKIT_API_KEY, process.env.LOFT_VOICE_LIVEKIT_API_SECRET];
