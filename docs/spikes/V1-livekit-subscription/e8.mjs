// E8: token TTL. Join with a 20 s token, stay past expiry, then force reconnects.
import { client, sleep, done, token, WS } from "./harness.mjs";
const R = "e8-" + Date.now();
const dec = (t) => { const p = JSON.parse(Buffer.from(t.split(".")[1], "base64url").toString()); return { iat: p.iat, nbf: p.nbf, exp: p.exp, ttl: p.exp - (p.nbf || p.iat) }; };
const t0 = Math.floor(Date.now() / 1000);
const L = await client(R, "L", { ttl: "20s" });
const st = await L.state();
console.log("issued exp-now", 20, "| refreshed count", st.tokenRefreshed, "| refreshed token", JSON.stringify(dec(st.lastToken)), "now", t0);
await sleep(30000);
console.log("after 30 s (past exp): disconnected?", (await L.state()).disconnected, "| state", await L.ev(() => window.room.state));
await L.ev(() => window.scenario("signal-reconnect")); await sleep(4000);
console.log("signal-reconnect:", (await L.events()).slice(-4).join(" | "), "| state", await L.ev(() => window.room.state));
await L.ev(() => window.scenario("full-reconnect")); await sleep(6000);
console.log("full-reconnect:", (await L.events()).slice(-4).join(" | "), "| state", await L.ev(() => window.room.state));
const s2 = await L.state(); console.log("refreshed count", s2.tokenRefreshed, JSON.stringify(dec(s2.lastToken)));
// a brand-new connect with the expired original token
const X = await client(R, "X", { ttl: "2s" }).catch((e) => ({ err: e.message.slice(0, 120) }));
await sleep(3000);
const tok = await token(R, "Y", "1s"); await sleep(2500);
const r = await L.page.context().newPage(); await r.goto("http://127.0.0.1:17890/");
console.log("connect with expired token:", await r.evaluate(([u, t]) => window.join(u, t, false).then(() => "ok", (e) => "error: " + e.message), [WS, tok]));
await done();
