// E5r (review I2): A allows only L; outsider O (autoSubscribe=true, never toggled) is in the room the whole time.
// Count O's inbound audio on every RTCPeerConnection every 100 ms across A's reconnect scenarios; print O's full log.
import { client, sleep, show, done } from "./harness.mjs";
const R = "e5r-" + Date.now();
const O = await client(R, "O", { autoSubscribe: true });
const L = await client(R, "L", { autoSubscribe: true });
const A = await client(R, "A");
await A.ev(() => window.perms(false, [{ participantIdentity: "L", allowAll: true }]));
await A.mic(); await sleep(3000);
const watch = async (label, ms) => {
  const t0 = Date.now(); let maxO = 0;
  while (Date.now() - t0 < ms) { maxO = Math.max(maxO, await O.ev(() => window.pcBytes())); await sleep(100); }
  console.log(label, "| O inbound audio bytes (all PCs, cumulative):", maxO, "| L:", await L.ev(() => window.pcBytes()));
};
await watch("baseline", 2000);
for (const sc of ["full-reconnect", "resume-reconnect", "signal-reconnect", "full-reconnect"]) {
  const before = await A.ev(() => window.room.localParticipant.sid);
  await A.ev((s) => window.scenario(s), sc);
  await watch("after A " + sc, 8000);
  console.log("   A sid", before, "->", await A.ev(() => window.room.localParticipant.sid), "| A track", await L.sid("A"));
}
await show("final O", O); await show("final L", L);
console.log("O full event log:\n  " + (await O.events()).join("\n  "));
console.log("A event log:\n  " + (await A.events()).join("\n  "));
await done();
