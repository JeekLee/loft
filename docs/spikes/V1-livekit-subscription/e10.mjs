// E10: permissions set BEFORE publishing; a fast-subscribing outsider (autoSubscribe=true) and a late joiner
import { client, sleep, show, done } from "./harness.mjs";
const R = "e10-" + Date.now();
const M = await client(R, "M", { autoSubscribe: true });   // outsider, subscribes to everything instantly
const L = await client(R, "L", { autoSubscribe: true });   // allowed
const A = await client(R, "A");
await A.ev(() => window.perms(false, [{ participantIdentity: "L", allowAll: true }]));
await A.mic(); await sleep(3000);
await show("E10 M (outsider, autoSubscribe)", M); console.log("   M bytes A", await M.bytes("A"));
await show("E10 L (allowed)", L); console.log("   L bytes A", await L.bytes("A"));
console.log("   M events:", (await M.events()).join(" | "));
const N = await client(R, "N", { autoSubscribe: true }); await sleep(3000);
await show("E10 N late joiner outsider", N); console.log("   N bytes A", await N.bytes("A"));
console.log("\n== E10b A republishes (mic off/on → new track) — allowAll per identity covers the new track?");
await A.ev(() => window.room.localParticipant.unpublishTrack([...window.room.localParticipant.audioTrackPublications.values()][0].track));
await sleep(1000); await A.mic(); await sleep(3000);
await show("E10b M", M); await show("E10b L", L); console.log("   L bytes", await L.bytes("A"), "M bytes", await M.bytes("A"));
await done();
