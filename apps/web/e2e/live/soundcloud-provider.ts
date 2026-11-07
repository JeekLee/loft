import { createServer } from "node:http";
import type { AddressInfo } from "node:net";

/** Public oEmbed and one short-link redirect, using the backend's existing transport overrides. */
export async function startSoundCloudProvider() {
  const server = createServer((request, response) => {
    const url = new URL(request.url ?? "/", "http://127.0.0.1");
    if (url.pathname === "/short/library123") {
      response.writeHead(302, { Location: "https://soundcloud.com/loft-e2e/library-track" }); response.end();
    } else if (url.pathname === "/oembed" && url.searchParams.get("url") === "https://soundcloud.com/loft-e2e/library-track") {
      response.writeHead(200, { "Content-Type": "application/json" });
      response.end(JSON.stringify({ title: "Library fixture track", author_name: "Loft Fixture", html: '<iframe src="https://w.soundcloud.com/player/?url=https%3A%2F%2Fapi.soundcloud.com%2Ftracks%2F579996300"></iframe>' }));
    } else { response.writeHead(404); response.end(); }
  });
  await new Promise<void>(resolve => server.listen(0, "127.0.0.1", resolve));
  // The runner owns this in-process fixture: it cannot keep a finished Playwright process alive.
  server.unref();
  const origin = `http://127.0.0.1:${(server.address() as AddressInfo).port}`;
  return { SPRING_APPLICATION_JSON: JSON.stringify({ loft: { playback: { soundcloud: { "oembed-url": `${origin}/oembed`, "short-url": `${origin}/short` } } } }) };
}
