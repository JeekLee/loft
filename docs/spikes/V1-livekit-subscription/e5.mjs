// E5: publisher-side track subscription permissions; E6: active speakers for unsubscribed publishers; E7: duplicate identity
import { client, svc, sleep, show, done } from "./harness.mjs";
const R = "e5-" + Date.now();
const A = await client(R, "A"); const B = await client(R, "B");
await A.mic(); await B.mic();
const L = await client(R, "L"); const M = await client(R, "M");
await sleep(1500);
const sidA = await L.sid("A");

console.log("== E6a nobody subscribed: speakers seen by L (autoSubscribe=false)");
await L.ev(() => (window.state.speakers = [])); await sleep(4000);
console.log("   L speakers:", JSON.stringify([...new Set(await L.ev(() => window.state.speakers))]));
await show("   L levels", L);

console.log("\n== E5a A allows only L: setTrackSubscriptionPermissions(false, [{participantIdentity:'L', allowAll:true}])");
await A.ev(() => window.perms(false, [{ participantIdentity: "L", allowAll: true }])); await sleep(1500);
await L.sub("A", true); await M.sub("A", true); await sleep(2500);
await show("E5a L", L); console.log("   L bytes A", await L.bytes("A"));
await show("E5a M", M); console.log("   M bytes A", await M.bytes("A"));

console.log("\n== E5b server UpdateSubscriptions(M,[A],true) against publisher deny");
await svc.updateSubscriptions(R, "M", [sidA], true); await sleep(2500);
await show("E5b M", M); console.log("   M bytes A", await M.bytes("A"));

console.log("\n== E6b speakers seen by M while denied A, and by L (subscribed A only)");
await M.ev(() => (window.state.speakers = [])); await L.ev(() => (window.state.speakers = [])); await sleep(4000);
console.log("   M speakers:", JSON.stringify([...new Set(await M.ev(() => window.state.speakers))]));
console.log("   L speakers:", JSON.stringify([...new Set(await L.ev(() => window.state.speakers))]));

console.log("\n== E5c A revokes L (allow nobody) while L subscribed");
await A.ev(() => window.perms(false, [])); await sleep(2500);
await show("E5c L", L); const lb = await L.bytes("A"); await sleep(1000); console.log("   L bytes A", lb, await L.bytes("A"));

console.log("\n== E5d A allows L and M again -> do the desired subscriptions resume by themselves?");
await A.ev(() => window.perms(false, [{ participantIdentity: "L", allowAll: true }, { participantIdentity: "M", allowAll: true }])); await sleep(2500);
await show("E5d L", L); await show("E5d M", M);

console.log("\n== E5e A full-reconnect: do the permissions survive? (A allows only L first)");
await A.ev(() => window.perms(false, [{ participantIdentity: "L", allowAll: true }])); await sleep(1500);
await A.ev(() => window.scenario("full-reconnect")); await sleep(6000);
await M.sub("A", false); await sleep(500); await M.sub("A", true); await sleep(2500);
await show("E5e A", A); await show("E5e M", M); console.log("   M bytes A", await M.bytes("A"));

console.log("\n== E7 duplicate identity: a second 'L' joins");
const L2 = await client(R, "L"); await sleep(2500);
console.log("   old L disconnected reason:", await L.ev(() => window.state.disconnected), "| new L:", (await L2.events()).slice(-2).join(" | "));
console.log("   participants:", (await svc.listParticipants(R)).map((p) => p.identity).join(","));
await done();
