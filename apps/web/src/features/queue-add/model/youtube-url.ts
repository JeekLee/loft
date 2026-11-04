const VIDEO_ID = /^[A-Za-z0-9_-]{11}$/u;
const HOSTS = new Set(["youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com", "youtu.be"]);

/**
 * The video id of a YouTube link in one of the shapes the server accepts (plan "모델 결정": `watch?v=`, `youtu.be/`,
 * `shorts/`, `music.youtube.com/watch?v=`, `embed/`), else `null`. The server parses again (PLY-001); this only lets
 * the dialog preview the video and say early that a link is not YouTube.
 */
export function youTubeVideoId(input: string): string | null {
  let url: URL;
  try {
    url = new URL(input.trim());
  } catch {
    return null;
  }
  if (!HOSTS.has(url.hostname)) return null;
  const segments = url.pathname.split("/").filter(Boolean);
  const candidate =
    url.hostname === "youtu.be"
      ? segments[0]
      : segments[0] === "watch"
        ? url.searchParams.get("v")
        : segments[0] === "shorts" || segments[0] === "embed"
          ? segments[1]
          : null;
  return candidate && VIDEO_ID.test(candidate) ? candidate : null;
}
