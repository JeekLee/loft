// E9: periodic token refresh cadence (watch 7 min) + JWT leeway on expired tokens
import { client, sleep, done, token, WS } from "./harness.mjs";
const R = "e9-" + Date.now();
const L = await client(R, "L", { ttl: "10m" });
const join = async (tok) => { const pg = await L.page.context().newPage(); await pg.goto("http://127.0.0.1:17890/"); const r = await pg.evaluate(([u, t]) => window.join(u, t, false).then(() => "ok", (e) => "error: " + e.message), [WS, tok]); await pg.close(); return r; };
const t30 = await token(R, "Y30", "1s"); const t70 = await token(R, "Y70", "1s"); const t130 = await token(R, "Y130", "1s");
await sleep(30000); console.log("expired 29 s ago:", await join(t30));
await sleep(40000); console.log("expired 69 s ago:", await join(t70));
await sleep(60000); console.log("expired 129 s ago:", await join(t130));
await sleep(300000);
console.log("L refresh events over ~7 min:", (await L.events()).filter((e) => e.includes("tokenRefreshed") || e.includes("connected")).join(" | "));
console.log("count", (await L.state()).tokenRefreshed, "state", await L.ev(() => window.room.state));
await done();
