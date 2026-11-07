// R18: identical explicit prose delimiters in Java and the shared conformance table.
const delimiters = /[\t\n\v\f\r \u0085\u00a0\u1680\u2000-\u200b\u2028\u2029\u202f\u205f\u3000\ufeff]+/u;
const leadingPunctuation = "(<[{\"'（＜［｛＂＇";
const hosts = new Set(["soundcloud.com", "www.soundcloud.com", "m.soundcloud.com", "on.soundcloud.com"]);
const trailingPunctuation = /[.,;:!?)\]}>"'，。．、；：！？）］｝〉》」』】＞＂＇]+$/u;

/** Shape only. The server resolves short links and verifies public tracks using oEmbed. */
export function soundCloudUrl(raw: string): string | null {
  for (let token of raw.split(delimiters)) {
    while (token && leadingPunctuation.includes(token[0]!)) token = token.slice(1);
    token = token.replace(trailingPunctuation, "");
    if (!/^https?:\/\//iu.test(token)) continue;
    let url: URL;
    try { url = new URL(token); } catch { continue; }
    if (!hosts.has(url.hostname)) continue;
    if (url.protocol !== "https:" || url.username || url.password || url.port || url.searchParams.has("secret_token")) return null;
    const parts = url.pathname.split("/").filter(Boolean);
    if (url.hostname === "on.soundcloud.com") {
      return parts.length === 1 && /^[A-Za-z0-9]+$/u.test(parts[0]!) ? `https://on.soundcloud.com/${parts[0]}` : null;
    }
    if (!["soundcloud.com", "www.soundcloud.com", "m.soundcloud.com"].includes(url.hostname)
      || parts.length !== 2 || ["sets", "likes", "reposts", "tracks", "albums", "popular-tracks"].includes(parts[1]!)
      || parts.some((part) => !/^[A-Za-z0-9_-]+$/u.test(part))) return null;
    return `https://soundcloud.com/${parts.join("/")}`;
  }
  return null;
}
