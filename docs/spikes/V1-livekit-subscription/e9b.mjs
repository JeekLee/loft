// E9b: periodic token refresh cadence with absolute timestamps (watch 6.5 min)
import { client, sleep, done } from "./harness.mjs";
const L = await client("e9b-" + Date.now(), "L", { ttl: "10m" });
await sleep(390000);
const ev = (await L.events()).filter((e) => e.includes("tokenRefreshed"));
const t0 = Number(ev[0].split(" ")[0]);
console.log("refreshes (s since first):", ev.map((e) => ((Number(e.split(" ")[0]) - t0) / 1000).toFixed(1)).join(", "));
await done();
