// E1–E4: listener self-subscribe, server UpdateSubscriptions, server UpdateParticipant(canSubscribe)
import { client, svc, sleep, show, done } from "./harness.mjs";
const R = "e1-" + Date.now();
const A = await client(R, "A"); const B = await client(R, "B");
await A.mic(); await B.mic();
const L = await client(R, "L");
await sleep(1500);
const sidA = await L.sid("A"), sidB = await L.sid("B");
console.log("sids", sidA, sidB);
await show("E0 joined autoSubscribe=false", L);

console.log("\n== E1 L self-subscribes to A");
await L.sub("A", true); await sleep(2500);
await show("E1", L); console.log("   bytes from A", await L.bytes("A"));

console.log("\n== E2 server UpdateSubscriptions(L,[B],true)");
await svc.updateSubscriptions(R, "L", [sidB], true); await sleep(2500);
await show("E2", L); console.log("   bytes from B", await L.bytes("B"));

console.log("\n== E3 server UpdateSubscriptions(L,[A],false), then L re-subscribes itself");
await svc.updateSubscriptions(R, "L", [sidA], false); await sleep(2000);
await show("E3a after server unsubscribe", L);
await L.sub("A", true); await sleep(2500);
await show("E3b after client re-subscribe", L); console.log("   bytes from A", await L.bytes("A"));

console.log("\n== E4 server UpdateParticipant(L, canSubscribe=false)");
const p = await svc.updateParticipant(R, "L", { permission: { canSubscribe: false, canPublish: true, canPublishData: false } });
console.log("   returned permission", JSON.stringify({ canSubscribe: p.permission.canSubscribe }));
await sleep(2500);
await show("E4a after canSubscribe=false", L);
const b1 = await L.bytes("A"); await sleep(1500); console.log("   bytes from A still growing?", b1, await L.bytes("A"));
await L.sub("A", false); await sleep(1000); await L.sub("A", true); await sleep(2500);
await show("E4b client tries to subscribe with canSubscribe=false", L);
await svc.updateSubscriptions(R, "L", [sidA, sidB], true); await sleep(2500);
await show("E4c server UpdateSubscriptions with canSubscribe=false", L);
console.log("   bytes", await L.bytes("A"), await L.bytes("B"));

console.log("\n== E4d restore canSubscribe=true");
await svc.updateParticipant(R, "L", { permission: { canSubscribe: true, canPublish: true, canPublishData: false } }); await sleep(2500);
await show("E4d", L);
await done();
