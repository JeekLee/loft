const urlToken = /https?:\/\/\S+/giu;
const soundCloudHost = /^https?:\/\/(?:[^/?#@]*@)?(?:soundcloud\.com|www\.soundcloud\.com|m\.soundcloud\.com|on\.soundcloud\.com)(?=[:/?#]|$)/iu;
const trailingPunctuation = /[.,;:!?)\]}>"'，。．、；：！？）］｝〉》」』】＞＂＇]+$/u;

/** Shape only. The server resolves short links and verifies public tracks using oEmbed. */
export function soundCloudUrl(raw: string): string | null {
  // Scan whole URL tokens so an embedded SoundCloud-looking substring in another host's URL cannot win.
  const candidate = (raw.match(urlToken) ?? [])
    .map((token) => token.replace(trailingPunctuation, ""))
    .find((token) => soundCloudHost.test(token));
  if (!candidate) return null;
  try {
    const url = new URL(candidate);
    if (url.protocol !== "https:" || url.username || url.password || url.port || url.searchParams.has("secret_token")) return null;
    const parts = url.pathname.split("/").filter(Boolean);
    if (url.hostname === "on.soundcloud.com") {
      return parts.length === 1 && /^[A-Za-z0-9]+$/u.test(parts[0]!) ? `https://on.soundcloud.com/${parts[0]}` : null;
    }
    if (!["soundcloud.com", "www.soundcloud.com", "m.soundcloud.com"].includes(url.hostname)
      || parts.length !== 2 || ["sets", "likes", "reposts", "tracks", "albums", "popular-tracks"].includes(parts[1]!)
      || parts.some((part) => !/^[A-Za-z0-9_-]+$/u.test(part))) return null;
    return `https://soundcloud.com/${parts.join("/")}`;
  } catch { return null; }
}
